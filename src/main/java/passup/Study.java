package passup;

import static passup.D.*;

import java.util.*;
import java.util.stream.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

@org.springframework.stereotype.Service
class Study {

  @Autowired
  Records db;

  static final List<String> types = List.of(
    "单选",
    "多选",
    "判断",
    "填空",
    "计算",
    "简答",
    "编程"
  );

  static boolean subjective(D q) {
    return Set.of("填空", "计算", "简答", "编程").contains(q.s("type"));
  }

  static String normalized(String value) {
    return value
      .toUpperCase(Locale.ROOT)
      .replaceAll("[,，、\\s]", "")
      .chars()
      .sorted()
      .collect(
        StringBuilder::new,
        StringBuilder::appendCodePoint,
        StringBuilder::append
      )
      .toString();
  }

  static boolean correct(D q, String value) {
    return normalized(q.s("answer")).equals(normalized(value));
  }

  void category(String key, String type, String sub) {
    D c = db.get("category", key);
    check(
      c.s("type").equals(type) && c.s("subject").equals(sub),
      "题目分类不匹配"
    );
  }

  D validate(D p) {
    var q = p.pick(
      "id subject chapter tags title type options answer explanation level image answerImages answerMismatch"
    );
    q.req("title");
    q.req("answer");
    check(
      types.contains(q.s("type")) &&
        List.of("简单", "中等", "困难").contains(q.s("level")),
      "题型或难度无效"
    );
    category(q.req("subject"), "subject", "");
    if (!q.s("chapter").isEmpty()) category(
      q.s("chapter"),
      "chapter",
      q.s("subject")
    );
    for (String tag : q.list("tags")) category(tag, "tag", q.s("subject"));
    if (!subjective(q)) {
      if (q.s("type").equals("判断")) q.put("options", List.of("正确", "错误"));
      String a = normalized(q.s("answer"));
      int n = q.list("options").size();
      check(
        n >= 2 &&
          n <= 26 &&
          q.list("options").stream().noneMatch(String::isBlank) &&
          a.chars().distinct().count() == a.length() &&
          a.chars().allMatch(c -> c >= 65 && c < 65 + n) &&
          (q.s("type").equals("多选") ? a.length() > 1 : a.length() == 1),
        "选项或答案无效，请用 ABC 等字母作答"
      );
      q.put("answer", a);
    }
    return q;
  }

  boolean allowed(D u, D c) {
    if (u.yes("admin")) return true;
    if (c == null || !"subject".equals(c.s("type"))) return false;
    if (c.yes("privateOnly")) return u.s("id").equals(c.req("uploader"));
    var audience = c.list("audience");
    return audience.contains(u.s("major")) || audience.contains(u.s("group"));
  }

  Set<String> subjects(D u, List<D> categories) {
    return categories.stream().filter(c -> c.s("type").equals("subject") && allowed(u,c))
      .map(c -> c.s("id")).collect(Collectors.toSet());
  }

  void requireSubject(D u, String subject) {
    check(allowed(u, db.find("category", subject)), "该科目未向你的专业或班级开放");
  }

  List<D> pool(D filter) {
    return db
      .all("question")
      .stream()
      .filter(
        q ->
          Stream.of("subject", "chapter", "type", "level").allMatch(
            k -> filter.s(k).isEmpty() || filter.s(k).equals(q.s(k))
          ) &&
          (filter.s("tag").isEmpty() ||
            q.list("tags").contains(filter.s("tag")))
      )
      .sorted(Comparator.comparingLong(q -> q.time("created")))
      .collect(Collectors.toCollection(ArrayList::new));
  }

  List<String> marked(String uid, String flag, Set<String> ids) {
    return db
      .all("mark")
      .stream()
      .filter(
        m ->
          m.s("owner").equals(uid) &&
          m.yes(flag) &&
          ids.contains(m.s("question"))
      )
      .map(m -> m.s("question"))
      .toList();
  }

  D mark(String uid, String q) {
    String key = uid + ":" + q;
    var m = db.find("mark", key);
    return m != null ? m : new D("id", key, "owner", uid, "question", q);
  }

  static String blankText(String value) {
    return value.strip().replaceAll("([$]{1,2})([^$]+)\\1", "$2").strip();
  }

  static boolean matchesBlank(String answer, String value) {
    return !value.isBlank() && Arrays.stream(answer.split("[；;]"))
      .anyMatch(option -> option.strip().equals(value.strip()) || blankText(option).equals(blankText(value)));
  }

  // Only the last three attempts can affect membership after a correction.
  void saveRecent(D mark, List<D> recent) {
    int streak = 0;
    for (int i = recent.size() - 1; i >= 0 && recent.get(i).yes("right"); i--) streak++;
    db.save("mark", mark.add("recent", recent, "streak", streak, "wrong", streak < recent.size()));
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void savePkMistakes(String uid, List<D> mistakes) {
    if (mistakes.isEmpty()) return;
    db.lock();
    for (D q : mistakes) {
      var m = mark(uid, q.req("id"));
      var recent = new ArrayList<>(m.rows("recent"));
      recent.add(new D("right", false));
      if (recent.size() > 3) recent.removeFirst();
      saveRecent(m, recent);
    }
  }

  String record(String uid, D q, boolean right, boolean exam) {
    String key = q.s("id");
    var m = mark(uid, key);
    var recent = new ArrayList<>(m.rows("recent"));
    if (!m.containsKey("recent") && m.yes("wrong")) {
      // Preserve progress on wrong answers recorded before the upgrade.
      recent.add(new D("right", false));
      for (int i = 0; i < m.i("streak"); i++) recent.add(new D("right", true));
    }
    var event = db.save("event", new D(
      "owner", uid, "subject", q.s("subject"), "question", key,
      "right", right, "exam", exam, "at", System.currentTimeMillis()
    ));
    recent.add(event.pick("id right"));
    if (recent.size() > 3) recent.removeFirst();
    saveRecent(m, recent);
    return event.req("id");
  }

  void reviseBlank(String uid, D q, boolean right) {
    var event = owned("event", new D("id", q.req("eventId")), uid);
    check(!event.yes("exam") && event.s("question").equals(q.req("id")), "作答记录不匹配");
    db.save("event", event.add("right", right));
    q.put("right", right);
    var m = mark(uid, q.req("id"));
    var recent = m.rows("recent");
    for (var item : recent) {
      if (event.req("id").equals(item.s("id"))) {
        item.put("right", right);
        saveRecent(m, recent);
        break;
      }
    }
  }

  static void prepare(List<D> qs, boolean shuffle) {
    for (D q : qs) {
      List<Integer> order = IntStream.range(0, q.list("options").size())
        .boxed()
        .collect(Collectors.toList());
      if (shuffle && q.s("type").endsWith("选")) Collections.shuffle(order);
      q.add("order", order);
    }
  }

  Set<String> lockedQuestions(String uid) {
    return db
      .all("attempt")
      .stream()
      .filter(a -> a.s("owner").equals(uid) && a.s("state").equals("考试中"))
      .flatMap(a -> a.rows("questions").stream())
      .map(q -> q.s("id"))
      .collect(Collectors.toSet());
  }

  D owned(String kind, D p, String uid) {
    var d = db.get(kind, p.req("id"));
    check(d.s("owner").equals(uid), "无权访问");
    return d;
  }

  static D practiceScope(D input) {
    var scope = input.pick("mode subject chapter tag type level list");
    scope.values().removeIf(v -> v == null || v.toString().isBlank());
    if (scope.s("mode").equals("背题") && !input.s("judgmentAnswer").isEmpty()) {
      String answer = input.s("judgmentAnswer");
      check(Set.of("A", "B").contains(answer) &&
        (scope.s("type").isEmpty() || scope.s("type").equals("判断")), "判断题筛选条件无效");
      scope.put("judgmentAnswer", answer);
    }
    return scope;
  }

  // Only keep the last filter per subject here. The round owns the order and position.
  D practiceSettings(String uid) {
    var settings = db.find("practiceSettings", uid);
    return settings == null ? new D("id", uid) : settings;
  }

  D view(D r) {
    var scope = practiceScope(parse(r.req("scope")));
    var subject = scope.req("subject");
    var settings = practiceSettings(r.req("owner"));
    if (!subject.equals(settings.s("last")) || !scope.equals(settings.get(subject))) {
      db.save("practiceSettings", settings.add("last", subject, subject, scope));
    }
    var qs = r.rows("questions");
    if (r.s("mode").equals("随机") && !r.yes("choicesRandomized")) {
      // Upgrade saved rounds once, keeping submitted answers and their order intact.
      prepare(qs.stream().filter(q -> !q.containsKey("value")).toList(), true);
      db.save("round", r.add("questions", qs, "choicesRandomized", true));
    }
    var locked = lockedQuestions(r.s("owner"));
    Map<String, D> visible = new HashMap<>();
    for (D q : qs) {
      check(!locked.contains(q.s("id")), "考试中不可练习本卷题目");
      if (!q.containsKey("value") && !r.s("mode").equals("背题")) {
        q.remove("answer");
        q.remove("answerImages");
        q.remove("answerMismatch");
        q.remove("explanation");
      } else {
        visible.put(q.s("id"), q);
      }
    }
    // Refresh explanations without changing the saved question or grading key.
    if (!visible.isEmpty()) {
      for (String raw : db.questions(List.copyOf(visible.keySet()))) {
        D latest = parse(raw);
        D snapshot = visible.get(latest.s("id"));
        String fields = "subject type title options image answer";
        if (snapshot.pick(fields).equals(latest.pick(fields))) {
          snapshot.put("explanation", latest.s("explanation"));
          snapshot.put("answerImages", latest.list("answerImages"));
        }
      }
    }
    return r.add("questions", qs);
  }

  D run(D u, String action, D p) {
    String uid = u.s("id");
    boolean admin = u.yes("admin");
    switch (action) {
      case "category": {
        check(admin, "无权限");
        p.req("name");
        String type = p.req("type");
        check(Set.of("subject", "tag", "chapter").contains(type), "类型错误");
        if (type.equals("subject") && p.containsKey("audience") && !p.yes("remove")) {
          var targets = p.list("audience").stream().distinct().toList();
          for (String key : targets) db.get("group",key);
          p.put("audience",targets);
        }
        if (!type.equals("subject")) category(p.req("subject"), "subject", "");
        if (!p.s("id").isEmpty()) {
          D old = db.get("category", p.s("id"));
          check(old.s("type").equals(type), "分类类型不匹配");
          if (old.yes("privateOnly")) {
            check(!p.containsKey("audience") || old.list("audience").equals(p.list("audience")),
              "个人题库不能共享或调整班级");
          } else if (type.equals("subject")) old.putAll(p.pick("audience"));
          if (p.yes("remove")) {
            String key = p.s("id");
            check(
              db
                .all("category")
                .stream()
                .noneMatch(c -> c.s("subject").equals(key)) &&
                db
                  .all("question")
                  .stream()
                  .noneMatch(
                    q -> q.containsValue(key) || q.list("tags").contains(key)
                  ),
              "请先迁移关联内容"
            );
            db.delete("category", key);
            return new D();
          }
          return db.save("category", old.add("name", p.s("name")));
        }
        return db.save("category", p.pick(type.equals("subject") ? "name type audience" : "name type subject"));
      }
      case "question": {
        check(admin, "无权限");
        if (p.yes("remove")) {
          if (p.containsKey("ids")) {
            String subject = p.req("subject");
            var ids = new LinkedHashSet<>(p.list("ids"));
            check(!ids.isEmpty(), "请先选择题目");
            for (String id : ids)
              check(subject.equals(db.get("question", id).s("subject")), "只能删除当前科目的题目");
            for (String id : ids) db.delete("question", id);
            return new D("deleted", ids.size());
          }
          db.delete("question", p.req("id"));
          return new D();
        }
        return db.save(
          "question",
          validate(p).add(
            "created",
            p.s("id").isEmpty()
              ? System.currentTimeMillis()
              : db.get("question", p.s("id")).time("created")
          )
        );
      }
      case "bank": {
        var categories = db.all("category");
        var visible = subjects(u,categories);
        List<D> qs = pool(new D());
        if (!admin) qs.removeIf(q -> !visible.contains(q.s("subject")));
        var ids = qs.stream().map(q -> q.s("id")).collect(Collectors.toSet());
        var settings = practiceSettings(uid);
        var last = settings.s("last");
        settings.keySet().retainAll(visible);
        return new D(
          "practiceSettings", settings,
          "lastSubject", visible.contains(last) ? last : "",
          "categories",
          admin ? categories : categories.stream()
            .filter(c -> visible.contains(c.s("type").equals("subject") ? c.s("id") : c.s("subject")))
            .map(c -> c.pick("id name type subject privateOnly")).toList(),
          "questions",
          admin
            ? qs
            : qs
                .stream()
                .map(q -> q.pick("id subject chapter tags type level"))
                .toList(),
          "wrong",
          marked(uid, "wrong", ids),
          "favorite",
          marked(uid, "favorite", ids)
        );
      }
      case "favorite":
      case "removeWrong": {
        requireSubject(u,db.get("question", p.req("id")).s("subject"));
        var m = mark(uid, p.req("id"));
        return db.save(
          "mark",
          action.equals("favorite")
            ? m.add("favorite", !m.yes("favorite"))
            : m.add("wrong", false, "streak", 0, "recent", List.of())
        );
      }
      case "practice": {
        requireSubject(u,p.req("subject"));
        String mode = p.req("mode");
        var filter = practiceScope(p);
        String scope = encode(filter);
        List<D> qs = pool(filter);
        String judgmentAnswer = filter.s("judgmentAnswer");
        if (!judgmentAnswer.isEmpty()) {
          qs.removeIf(q -> !q.s("type").equals("判断") || !q.s("answer").equals(judgmentAnswer));
        }
        if (!p.s("list").isEmpty()) {
          var keys = marked(uid, p.s("list"), qs.stream().map(q -> q.s("id")).collect(Collectors.toSet()));
          qs.removeIf(q -> !keys.contains(q.s("id")));
        }
        if (!judgmentAnswer.isEmpty()) {
          String label = judgmentAnswer.equals("A") ? "正确" : "错误";
          check(!qs.isEmpty(), "当前范围内暂无答案为“" + label + "”的判断题");
        }
        check(!qs.isEmpty(), "暂无题目，请调整筛选范围");
        var eligible = qs.stream().map(q -> q.s("id")).collect(Collectors.toSet());
        for (D old : db.all("round")) {
          if (!old.s("owner").equals(uid) ||
              !practiceScope(parse(old.req("scope"))).equals(filter)) continue;
          if (!p.yes("restart")) {
            var saved = old.rows("questions");
            var current = saved.get(old.i("index"));
            // Keep the saved order and answers, dropping removed questions or marks.
            var remaining = new ArrayList<D>();
            int index = 0;
            for (var item : saved) {
              if (item == current) index = remaining.size();
              if (eligible.remove(item.s("id"))) remaining.add(item);
            }
            if (!remaining.isEmpty()) {
              boolean changed = remaining.size() != saved.size();
              if (!p.s("list").isEmpty() && !eligible.isEmpty()) {
                qs.removeIf(item -> !eligible.contains(item.s("id")));
                boolean random = mode.equals("随机");
                if (random) Collections.shuffle(qs);
                prepare(qs, random || u.yes("shuffle"));
                remaining.addAll(qs);
                changed = true;
              }
              if (changed) db.save("round", old.add(
                "questions", remaining, "index", Math.min(index, remaining.size() - 1)
              ));
              return view(old);
            }
          }
          db.delete("round", old.s("id"));
        }
        boolean random = mode.equals("随机");
        if (random) Collections.shuffle(qs);
        prepare(qs, random || u.yes("shuffle"));
        return view(
          db.save(
            "round",
            new D(
              "owner",
              uid,
              "scope",
              scope,
              "mode",
              mode,
              "choicesRandomized",
              random,
              "index",
              0,
              "questions",
              qs
            )
          )
        );
      }
      default: {
        var r = owned("round", p, uid);
        requireSubject(u,parse(r.req("scope")).req("subject"));
        if (action.equals("resume")) return view(r);
        var qs = r.rows("questions");
        int index = p.i("index");
        check(index >= 0 && index < qs.size(), "题号错误");
        var q = qs.get(index);
        if (action.equals("answer") && !r.s("mode").equals("背题")) {
          boolean blank = q.s("type").equals("填空");
          boolean selfRated = p.get("right") instanceof Boolean;
          if (!q.containsKey("right")) {
            if (!q.containsKey("value")) q.put("value", p.req("value"));
            if (blank || !subjective(q) || selfRated) {
              boolean right;
              if (!subjective(q)) right = correct(q, q.s("value"));
              else if (selfRated) right = p.yes("right");
              else right = matchesBlank(q.s("answer"), q.s("value"));
              q.put("right", right);
              String eventId = record(uid, q, right, false);
              if (blank) q.put("eventId", eventId);
            }
          } else if (blank && q.containsKey("eventId") && selfRated && q.yes("right") != p.yes("right")) {
            reviseBlank(uid, q, p.yes("right"));
          }
        }
        return view(db.save("round", r.add("index", index, "questions", qs)));
      }
    }
  }
}
