package passup;

import static passup.D.*;

import java.util.*;
import java.util.stream.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

@org.springframework.stereotype.Service
class Reports {

  @Autowired
  Records db;

  @Autowired
  Study study;

  @Autowired
  @org.springframework.context.annotation.Lazy
  Tutor tutor;

  D run(D u, String action, D p) {
    String uid = u.s("id");
    boolean admin = u.yes("admin");
    long now = System.currentTimeMillis();
    switch (action) {
      case "countdown": {
        check(admin, "无权限");
        if (!p.s("id").isEmpty()) db.get("countdown", p.req("id"));
        if (p.yes("remove")) {
          db.delete("countdown", p.req("id"));
          return new D();
        }
        check(
          p.req("title").length() <= 60 && p.time("at") > now,
          "请填写考试名称和未来的考试时间"
        );
        return db.save(
          "countdown",
          new D("id", p.s("id"), "title", p.s("title"), "at", p.time("at"))
        );
      }
      case "news":
        return new D(
          "countdowns",
          db
            .all("countdown")
            .stream()
            .filter(c -> admin || c.time("at") > now)
            .sorted(Comparator.comparingLong(c -> c.time("at")))
            .toList(),
          "notices",
          db.all("notice"),
          "feedback",
          db
            .all("feedback")
            .stream()
            .filter(f -> admin || f.s("owner").equals(uid))
            .toList()
        );
      case "feedback": {
        var q = db.get("question", p.req("question"));
        study.requireSubject(u,q.req("subject"));
        return db.save(
          "feedback",
          new D(
            "owner",
            uid,
            "question",
            q.s("id"),
            "title",
            q.s("title"),
            "revision",
            q.s("created"),
            "text",
            p.req("text"),
            "at",
            now
          )
        );
      }
      case "resolve":
        check(admin, "无权限");
        return db.save(
          "feedback",
          db.get("feedback", p.req("id")).add("result", p.req("result"))
        );
      case "notice": {
        check(admin, "无权限");
        if (p.yes("remove")) {
          db.delete("notice", p.req("id"));
          return new D();
        }
        p.req("title");
        p.req("text");
        return db.save("notice", p.pick("id title text").add("at", now));
      }
    }
    var events = db
      .all("event")
      .stream()
      .filter(e -> !e.yes("exam"))
      .toList();
    if (action.equals("dashboard")) {
      check(admin, "无权限");
      return new D(
        "usage",
        db.all("usage"),
        "events",
        events,
        "users",
        db
          .all("user")
          .stream()
          .filter(x -> !x.yes("deleted"))
          .map(x -> x.pick("id last name"))
          .toList(),
        "model",
        tutor.modelName(),
        "configured",
        tutor.configured()
      );
    }
    var visible = study.subjects(u,db.all("category"));
    var mine = events
      .stream()
      .filter(e -> e.s("owner").equals(uid) && visible.contains(e.s("subject")))
      .toList();
    var date = java.time.LocalDate.now(java.time.ZoneId.of("Asia/Shanghai"));
    long from = switch (p.s("period")) {
      case "今日" -> date
        .atStartOfDay(java.time.ZoneId.of("Asia/Shanghai"))
        .toInstant()
        .toEpochMilli();
      case "本周" -> date
        .with(java.time.DayOfWeek.MONDAY)
        .atStartOfDay(java.time.ZoneId.of("Asia/Shanghai"))
        .toInstant()
        .toEpochMilli();
      default -> 0;
    };
    String scope = p.s("scope");
    var leaderboard = new ArrayList<D>();
    for (var x : db.all("user")) {
      if (
        x.yes("disabled") ||
        x.yes("admin") ||
        (Set.of("major", "group").contains(scope) &&
          !x.s(scope).equals(u.s(scope)))
      ) continue;
      var rows = events
        .stream()
        .filter(e -> e.time("at") >= from && e.s("owner").equals(x.s("id")))
        .toList();
      if (!rows.isEmpty()) leaderboard.add(
        new D(
          "name",
          x.s("name"),
          "count",
          rows.size(),
          "rate",
          (rows
            .stream()
            .filter(e -> e.yes("right"))
            .count() *
            1d) /
            rows.size()
        )
      );
    }
    return new D("events", mine, "board", leaderboard);
  }
}
