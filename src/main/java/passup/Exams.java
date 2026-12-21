package passup;

import static passup.D.*;
import static passup.Study.*;

import java.util.*;
import java.util.stream.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

@org.springframework.stereotype.Service
class Exams {

  @Autowired
  Records db;

  @Autowired
  Study study;

  static final String LIVE = "考试中",
    DONE = "已发布";

  List<D> draw(D p) {
    p.req("subject");
    var pool = study.pool(p);
    Collections.shuffle(pool);
    D counts = JSON.convertValue(p.get("counts"), D.class);
    List<D> result = new ArrayList<>();
    List<String> missing = new ArrayList<>();
    for (String t : types) {
      int n = counts.i(t);
      check(n >= 0, "数量无效");
      var selected = pool
        .stream()
        .filter(q -> q.s("type").equals(t))
        .limit(n)
        .toList();
      if (selected.size() < n) missing.add(
        t + "缺 " + (n - selected.size()) + " 题"
      );
      selected.forEach(q -> result.add(q.add("points", 1)));
    }
    check(missing.isEmpty(), String.join("，", missing));
    check(!result.isEmpty(), "请选择题量");
    return result;
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 5000)
  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void expire() {
    db.lock();
    long now = System.currentTimeMillis();
    for (var a : db.all("attempt"))
      if (a.s("state").equals(LIVE) && a.time("end") <= now) submit(a);
  }

  D view(D a, boolean admin) {
    var qs = a.rows("questions");
    boolean live = a.s("state").equals(LIVE);
    var locked = study.lockedQuestions(a.s("owner"));
    for (var q : qs) {
      if (live || (!admin && locked.contains(q.s("id")))) {
        q.remove("answer");
        q.remove("answerImages");
        q.remove("answerMismatch");
        q.remove("explanation");
      }
      if (!admin && !a.s("state").equals(DONE)) q.remove("score");
    }
    return a.add("questions", qs, "now", System.currentTimeMillis());
  }

  void publish(D a, List<D> qs) {
    int total = 0;
    for (var q : qs) {
      check(q.containsKey("score"), "仍有待评题");
      total += q.i("score");
      study.record(a.s("owner"), q, q.i("score") == q.i("points"), true);
    }
    a.add(
      "state",
      DONE,
      "total",
      total,
      "published",
      System.currentTimeMillis()
    );
  }

  void submit(D a) {
    if (!LIVE.equals(a.s("state"))) return;
    var qs = a.rows("questions");
    for (var q : qs) {
      if (q.s("value").isEmpty()) q.put("score", 0);
      else if (!subjective(q)) q.put(
        "score",
        correct(q, q.s("value")) ? q.i("points") : 0
      );
    }
    boolean self = a.s("paper").isEmpty();
    a.add(
      "questions",
      qs,
      "state",
      self ? "待自评" : "待阅卷",
      "submitted",
      Math.min(System.currentTimeMillis(), a.time("end"))
    );
    if (self && qs.stream().allMatch(q -> q.containsKey("score"))) publish(
      a,
      qs
    );
    db.save("attempt", a);
  }

  D run(D u, String action, D p) {
    boolean admin = u.yes("admin");
    String uid = u.s("id");
    long now = System.currentTimeMillis();
    expire();
    switch (action) {
      case "draw":
        check(admin, "无权限");
        return Api.items(draw(p));
      case "paper": {
        check(admin, "无权限");
        p.req("title");
        p.req("subject");
        check(
          p.time("open") < p.time("close") &&
            p.i("limit") > 0 &&
            p.i("minutes") > 0,
          "检查时间、次数和时长"
        );
        if (!p.s("id").isEmpty()) check(
          !db.get("paper", p.s("id")).yes("published"),
          "已发布试卷不可覆盖"
        );
        var seen = new HashSet<String>();
        var qs = new ArrayList<D>();
        for (D item : p.rows("questions")) {
          var q = db.get("question", item.req("id"));
          check(
            q.s("subject").equals(p.s("subject")) &&
              seen.add(q.s("id")) &&
              item.i("points") > 0 &&
              item.i("points") <= 10000,
            "题目重复、科目不符或分值无效"
          );
          qs.add(q.add("points", item.i("points")));
        }
        check(!qs.isEmpty(), "试卷为空");
        return db.save(
          "paper",
          p.pick("id title subject open close minutes limit published").add(
            "questions",
            qs,
            "max",
            qs
              .stream()
              .mapToInt(q -> q.i("points"))
              .sum()
          )
        );
      }
      case "papers":
        var visible = study.subjects(u,db.all("category"));
        return Api.items(
          db
            .all("paper")
            .stream()
            .filter(x -> admin || (x.yes("published") && visible.contains(x.s("subject"))))
            .map(x ->
              admin
                ? x
                : x.pick("id title subject open close minutes limit max")
            )
            .toList()
        );
      case "attempts":
        var available = study.subjects(u,db.all("category"));
        return Api.items(
          db
            .all("attempt")
            .stream()
            .filter(
              a ->
                a.s("owner").equals(uid) || (admin && !a.s("paper").isEmpty())
            )
            .filter(a -> admin || available.contains(a.rows("questions").getFirst().s("subject")))
            .map(a -> {
              D d = a.pick(
                "id owner name title state paper total max end submitted published"
              );
              if (admin && a.s("state").equals(DONE)) d.put(
                "results",
                a
                  .rows("questions")
                  .stream()
                  .map(q -> q.i("points") == q.i("score"))
                  .toList()
              );
              return d;
            })
            .toList()
        );
      case "mock":
      case "start": {
        boolean self = action.equals("mock");
        D paper = self ? p : db.get("paper", p.req("id"));
        study.requireSubject(u,paper.req("subject"));
        long end = now + paper.i("minutes") * 60000L;
        check(end > now, "时长无效");
        if (!self) {
          check(
            paper.yes("published") &&
              now >= paper.time("open") &&
              now < paper.time("close"),
            "当前不在开放时间内"
          );
          var previous = db
            .all("attempt")
            .stream()
            .filter(
              a -> a.s("owner").equals(uid) && a.s("paper").equals(p.s("id"))
            )
            .toList();
          for (var a : previous)
            if (a.s("state").equals(LIVE)) return view(a, admin);
          check(previous.size() < paper.i("limit"), "次数已用完");
          end = Math.min(end, paper.time("close"));
        }
        var qs = self ? draw(p) : paper.rows("questions");
        prepare(qs, u.yes("shuffle"));
        return view(
          db.save(
            "attempt",
            new D(
              "owner",
              uid,
              "name",
              u.s("name"),
              "paper",
              self ? "" : paper.s("id"),
              "title",
              self
                ? "自主模拟 · " + db.get("category", p.s("subject")).s("name")
                : paper.s("title"),
              "state",
              LIVE,
              "end",
              end,
              "questions",
              qs,
              "max",
              self ? qs.size() : paper.i("max")
            )
          ),
          admin
        );
      }
      default: {
        D a = db.get("attempt", p.req("id"));
        boolean mine = a.s("owner").equals(uid),
          self = a.s("paper").isEmpty();
        check(mine || (admin && !self), "无权查看该答卷");
        study.requireSubject(u,a.rows("questions").getFirst().s("subject"));
        boolean live = a.s("state").equals(LIVE);
        var qs = a.rows("questions");
        if (action.equals("save") || action.equals("submit")) {
          check(mine, "不能代答");
          if (live && p.containsKey("values")) {
            var answers = p.list("values");
            check(answers.size() == qs.size(), "答案数量不匹配");
            for (int i = 0; i < qs.size(); i++) qs.get(i).put(
              "value",
              answers.get(i)
            );
            db.save("attempt", a.add("questions", qs));
          }
          if (action.equals("submit")) submit(a);
        }
        if (action.equals("score") && !a.s("state").equals(DONE)) {
          check(!live && (self ? mine : admin), "不可评分");
          var scores = p.list("scores");
          for (int i = 0; i < qs.size(); i++) {
            D q = qs.get(i);
            if (
              subjective(q) &&
              !q.s("value").isEmpty() &&
              i < scores.size() &&
              !Set.of("", "null").contains(scores.get(i))
            ) {
              int n = Integer.parseInt(scores.get(i));
              check(n >= 0 && n <= q.i("points"), "评分超出范围");
              q.put("score", n);
            }
          }
          a.put("questions", qs);
          if (p.yes("publish")) publish(a, qs);
          db.save("attempt", a);
        }
        return view(a, admin);
      }
    }
  }
}
