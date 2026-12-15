package passup;

import static passup.D.*;

import java.util.*;
import org.springframework.stereotype.Service;

@Service
class Duels {

  final Records db;
  final Study study;

  Duels(Records db, Study study) {
    this.db = db;
    this.study = study;
  }

  D summary(D d, String uid) {
    boolean host = uid.equals(d.s("host"));
    String me = host ? "host" : "guest",
      other = host ? "guest" : "host";
    D result = d
      .pick("id title count at")
      .add("host", host, "done", d.containsKey(me + "Score"));
    if (result.yes("done")) {
      result.add("score", d.i(me + "Score"), "ms", d.time(me + "Ms"));
      if (d.containsKey(other + "Score")) {
        int diff = Integer.compare(result.i("score"), d.i(other + "Score"));
        if (diff == 0) diff = Long.compare(
          d.time(other + "Ms"),
          result.time("ms")
        );
        result.add(
          "opponent",
          d.s(other + "Name"),
          "otherScore",
          d.i(other + "Score"),
          "otherMs",
          d.time(other + "Ms"),
          "result",
          diff > 0 ? "胜" : diff < 0 ? "负" : "平"
        );
      }
    }
    return result;
  }

  D run(D u, String action, D p) {
    check(!u.yes("admin"), "仅学生可参加");
    String uid = u.req("id");
    long now = System.currentTimeMillis();
    if (action.equals("arena")) {
      return new D(
        "items",
        db
          .all("duel")
          .stream()
          .filter(d -> uid.equals(d.s("host")) || uid.equals(d.s("guest")))
          .sorted(Comparator.comparingLong((D d) -> d.time("at")).reversed())
          .map(d -> summary(d, uid))
          .toList()
      );
    }
    check(study.lockedQuestions(uid).isEmpty(), "考试期间不可参加 PK");
    D d;
    List<D> qs;
    if (action.equals("challenge")) {
      study.requireSubject(u,p.req("subject"));
      var sub = db.get("category", p.req("subject"));
      qs = study.pool(p.pick("subject"));
      qs.removeIf(Study::subjective);
      check(!qs.isEmpty(), "该科目暂无客观题");
      Collections.shuffle(qs);
      qs = qs.subList(0, Math.min(10, qs.size()));
      String code = id().substring(0, 8);
      check(db.find("duel", code) == null, "请重新发起");
      d = new D(
        "id",
        code,
        "title",
        sub.s("name"),
        "count",
        qs.size(),
        "at",
        now,
        "host",
        uid,
        "hostName",
        u.s("name"),
        "hostStart",
        now
      );
      db.save("duelPaper", new D("id", code, "questions", qs));
    } else {
      String code = p.req("id").toLowerCase(Locale.ROOT);
      d = db.get("duel", code);
      qs = db.get("duelPaper", code).rows("questions");
      study.requireSubject(u,qs.getFirst().s("subject"));
      if (
        action.equals("joinPK") &&
        !uid.equals(d.s("host")) &&
        !uid.equals(d.s("guest"))
      ) {
        check(
          d.containsKey("hostScore") && d.s("guest").isEmpty(),
          "挑战未开放或已有好友加入"
        );
        d.add("guest", uid, "guestName", u.s("name"), "guestStart", now);
      }
    }
    String side = uid.equals(d.s("host")) ? "host" : "guest";
    check(uid.equals(d.s(side)), "无权访问");
    check(!d.containsKey(side + "Score"), "已提交，请刷新战绩");
    if (action.equals("finishPK")) {
      var answers = p.list("answers");
      check(answers.size() == qs.size(), "请答完全部题目");
      int score = 0;
      for (int i = 0; i < qs.size(); i++) {
        check(!answers.get(i).isBlank(), "请答完全部题目");
        if (Study.correct(qs.get(i), answers.get(i))) score++;
      }
      d.add(side + "Score", score, side + "Ms", now - d.time(side + "Start"));
      return summary(db.save("duel", d), uid);
    }
    db.save("duel", d);
    return summary(d, uid).add(
      "start",
      d.time(side + "Start"),
      "questions",
      qs
        .stream()
        .map(q -> q.pick("type title image options"))
        .toList()
    );
  }
}
