package passup;

import static passup.D.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.*;
import java.util.stream.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class Api {

  @Autowired
  Records db;

  @Autowired
  Reports reports;

  @Autowired
  Exams exams;

  @Autowired
  Study study;

  @Autowired
  Duels duels;

  @Autowired
  StringRedisTemplate redis;

  @Value("${admin.password:}")
  String bootstrap;

  final BCryptPasswordEncoder crypt = new BCryptPasswordEncoder();
  final Map<String, Integer> rates =
    new java.util.concurrent.ConcurrentHashMap<>();

  @ExceptionHandler({
    ResponseStatusException.class,
    IllegalArgumentException.class,
    ClassCastException.class,
  })
  ResponseEntity<D> error(Exception e) {
    return ResponseEntity.badRequest().body(
      new D(
        "error",
        e instanceof ResponseStatusException r
          ? r.getReason()
          : "输入格式不正确"
      )
    );
  }

  @PostMapping("/api/{action}")
  public D post(
    @RequestHeader(value = "X-Session", defaultValue = "") String token,
    @PathVariable String action,
    @RequestBody D p,
    HttpServletRequest request
  ) {
    if (Set.of("login", "recover", "register", "activate").contains(action)) {
      String key =
        "passup:" +
        request.getRemoteAddr() +
        ":" +
        System.currentTimeMillis() / 60000;
      if (System.getenv("REDIS_HOST") != null) {
        Long n = redis.opsForValue().increment(key);
        if (n == 1) redis.expire(key, java.time.Duration.ofMinutes(2));
        check(n <= 30, "请稍后重试");
      } else {
        rates
          .keySet()
          .removeIf(k -> !k.endsWith(":" + System.currentTimeMillis() / 60000));
        check(rates.merge(key, 1, Integer::sum) <= 30, "请稍后重试");
      }
    }
    // Access checks from open student tabs do not need the global write lock.
    if (action.equals("access")) return blockStatus(sessionUser(token));
    return transaction.run(token, action, p);
  }

  @org.springframework.context.annotation.Lazy
  @Autowired
  Api transaction;

  static final String PERMANENT_NOTICE =
    "由于您多次违反平台规定，您的账号已被永久封禁，如需解除请联系管理员";

  // Older clients allowed a second rename. The count survives that rename.
  static boolean permanent(D u) {
    return u.i("nameBlockCount") >= 2 && u.i("nameBlockCount") > u.i("releasedBlockCount");
  }

  static D blockStatus(D u) {
    boolean permanent = permanent(u);
    return new D("nameBlocked", permanent || u.yes("nameBlocked"), "permanent", permanent,
      "renameAfterRelease", !permanent && u.yes("nameBlocked") && u.i("releasedBlockCount") > 0);
  }

  D user(String token) {
    var u = sessionUser(token);
    check(!permanent(u), PERMANENT_NOTICE);
    check(!u.yes("nameBlocked"), "请先修改真实姓名");
    return u;
  }

  private D sessionUser(String token) {
    var session = db.find("session", token);
    check(
      session != null && session.time("until") > System.currentTimeMillis(),
      "请重新登录"
    );
    var u = db.get("user", session.s("owner"));
    check(
      !u.yes("pending") &&
        !u.yes("disabled") &&
        u.s("epoch").equals(session.s("epoch")),
      "请重新登录"
    );
    return u;
  }

  D login(D u) {
    check(!u.yes("disabled"), "账号已停用");
    var s = db.save(
      "session",
      new D(
        "owner",
        u.s("id"),
        "until",
        System.currentTimeMillis() + 604800000,
        "epoch",
        u.s("epoch")
      )
    );
    return new D("token", s.s("id"));
  }

  D info(D u) {
    var result = u
      .pick(
        "id name major group admin disabled balance manualSubmit auto shuffle dark pending"
      )
      .add("studentId", number(u));
    result.putAll(blockStatus(u));
    return result;
  }

  D config() {
    var c = db.find("config", "site");
    return c == null
      ? new D("id", "site", "gift", 30, "rate", 50, "contact", "请联系管理员")
      : c;
  }

  void password(D u, D p) {
    String value = p.req("password");
    check(u.yes("admin") || !value.equals(number(u)), "新密码不能与学号相同");
    check(
      value.length() >= 8 &&
        value.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 72,
      "密码须为 8 至 72 字节，且至少 8 个字符"
    );
    u.add("password", crypt.encode(value), "epoch", id());
  }

  String reset(D u, D p) {
    password(u, p);
    String code = id();
    u.add("recovery", crypt.encode(code));
    db.save("user", u);
    return code;
  }

  void organization(D p) {
    var g = db.get("group", p.req("group"));
    check(
      g.s("type").equals("class") && g.s("parent").equals(p.req("major")),
      "班级与专业不匹配"
    );
  }

  static String number(D u) {
    return u.s("studentId").isEmpty() ? u.s("username") : u.s("studentId");
  }

  static void email(D p) {
    check(
      p.s("email").matches("[^@\\s]+@[^@\\s]+[.][^@\\s]+"),
      "请填写有效的预留邮箱"
    );
  }

  D account(D p) {
    check(!p.s("studentId").isEmpty(), "请填写学号");
    return db
      .all("user")
      .stream()
      .filter(u -> number(u).equalsIgnoreCase(p.s("studentId")))
      .findFirst()
      .orElse(null);
  }

  D create(D p, D pending) {
    D invite = null;
    if (pending == null) {
      invite = db.get("invite", p.req("code"));
      check(
        invite.i("uses") > 0 &&
          invite.time("expires") > System.currentTimeMillis(),
        "邀请码已失效"
      );
    }
    organization(p);
    if (pending != null) {
      check(pending.s("name").isEmpty() || pending.s("name").equals(p.s("name")),
        "姓名与导入名单不一致，请核对学号和真实姓名，或联系管理员");
      for (String field : List.of("major", "group"))
        check(pending.s(field).isEmpty() || pending.s(field).equals(p.s(field)), "请选择名单中登记的专业和班级");
    }
    email(p);
    check(!p.s("name").isEmpty(), "请填写真实姓名");
    String no = p.s("studentId");
    check(Roster.valid(no), "学号格式不正确");
    if (pending == null) check(account(p) == null, "学号已存在");
    else check(number(pending).equals(no), "学号不可更改");
    D u = pending == null ? new D("studentId", no, "balance", 0) : pending;
    u.add(
      "pending",
      false,
      "name",
      p.s("name"),
      "email",
      p.s("email"),
      "major",
      p.s("major"),
      "group",
      p.s("group")
    );
    String code = reset(u, p);
    if (invite != null) db.save(
      "invite",
      invite.add("uses", invite.i("uses") - 1)
    );
    int gift = config().i("gift");
    if (gift > 0) change(u, gift, "注册赠送", "system", id());
    return login(u).add("recovery", code);
  }

  void change(D u, int amount, String why, String actor, String ref) {
    int balance = Math.addExact(u.i("balance"), amount);
    check(balance >= 0, "余额不足");
    db.save("user", u.add("balance", balance));
    db.save(
      "ledger",
      new D(
        "id",
        ref,
        "owner",
        u.s("id"),
        "amount",
        amount,
        "balance",
        balance,
        "reason",
        why,
        "actor",
        actor,
        "at",
        System.currentTimeMillis()
      )
    );
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public D run(String token, String action, D p) {
    db.lock();
    long now = System.currentTimeMillis();
    switch (action) {
      case "groups":
        return items(db.all("group"));
      case "register":
        return create(p, null);
      case "activate": {
        D ticket = db.get("setup", p.req("setupToken"));
        D pending = db.get("user", ticket.s("owner"));
        check(
          ticket.time("until") > now &&
            pending.yes("pending") &&
            !pending.yes("disabled") &&
            ticket.s("epoch").equals(pending.s("epoch")),
          "请重新登录"
        );
        D result = create(p, pending);
        db.delete("setup", ticket.s("id"));
        return result;
      }
      case "login": {
        D u = account(p);
        if (
          u == null &&
          p.s("studentId").equals("admin") &&
          !bootstrap.isBlank() &&
          bootstrap.equals(p.s("password"))
        ) {
          u = new D("admin", true, "studentId", "admin", "name", "管理员");
          password(u, p);
          db.save("user", u);
        }
        if (u != null && u.yes("pending")) {
          check(
            !u.yes("disabled") && number(u).equals(p.s("password")),
            "学号或密码错误"
          );
          D ticket = db.save(
            "setup",
            new D(
              "owner",
              u.s("id"),
              "epoch",
              u.s("epoch"),
              "until",
              now + 900000
            )
          );
          return new D("setupToken", ticket.s("id"), "studentId", number(u));
        }
        check(
          u != null && crypt.matches(p.req("password"), u.s("password")),
          "账号或密码错误"
        );
        db.save("user", u.add("last", now));
        return login(u);
      }
      case "recover": {
        D u = account(p);
        check(
          u != null &&
            !u.yes("disabled") &&
            !u.yes("pending") &&
            crypt.matches(p.s("recovery"), u.s("recovery")) &&
            (u.s("email").isEmpty() || u.s("email").equals(p.s("email"))),
          "恢复信息不匹配"
        );
        return new D("recovery", reset(u, p));
      }
    }
    D u = switch (action) {
      case "me", "logout", "correctName" -> sessionUser(token);
      default -> user(token);
    };
    String uid = u.s("id");
    switch (action) {
      case "correctName": {
        check(!permanent(u), PERMANENT_NOTICE);
        check(!u.yes("admin") && u.yes("nameBlocked"), "账号无需修改姓名");
        check(p.get("name") instanceof String, "请填写真实姓名");
        String name = p.s("name").strip();
        String compact = name.replaceAll("[\\p{Z}\\s\\p{Cf}]", "");
        check(!compact.equalsIgnoreCase(u.s("name").replaceAll("[\\p{Z}\\s\\p{Cf}]", "")),
          "请填写与原姓名不同的真实姓名");
        check(name.length() <= 80 && compact.codePoints().anyMatch(Character::isLetter)
          && !compact.equalsIgnoreCase(number(u)), "请填写真实姓名");
        db.save("user", u.add("name", name, "nameBlocked", false));
        return info(u);
      }
      case "me":
        if (permanent(u) || u.yes("nameBlocked")) return info(u).pick("id studentId name nameBlocked permanent renameAfterRelease dark");
        return info(u).add(
          "config",
          config().pick("gift rate contact"),
          "email",
          u.s("email")
        );
      case "logout":
        db.delete("session", token);
        return new D();
      case "ledger":
        return items(
          db
            .all("ledger")
            .stream()
            .filter(x -> u.yes("admin") || x.s("owner").equals(uid))
            .toList()
        );
      case "profile": {
        if (p.containsKey("email") || !p.s("password").isEmpty()) {
          check(crypt.matches(p.req("old"), u.s("password")), "原密码错误");
          if (p.containsKey("email")) {
            if (!u.yes("admin") || !p.s("email").isEmpty()) email(p);
            u.put("email", p.s("email"));
          }
          if (!p.s("password").isEmpty()) password(u, p);
        }
        if (p.containsKey("manualSubmit")) {
          check(p.get("manualSubmit") instanceof Boolean, "请选择提交方式");
          u.put("manualSubmit", p.get("manualSubmit"));
        }
        u.putAll(p.pick("auto shuffle dark"));
        db.save("user", u);
        return info(u);
      }
    }
    if (Set.of("arena", "challenge", "joinPK", "finishPK").contains(action)) {
      return duels.run(u, action, p);
    }
    if (
      Set.of(
        "category",
        "question",
        "bank",
        "practice",
        "answer",
        "position",
        "favorite",
        "removeWrong",
        "resume"
      ).contains(action)
    ) return study.run(u, action, p);
    if (
      Set.of(
        "draw",
        "paper",
        "papers",
        "mock",
        "start",
        "attempts",
        "attempt",
        "save",
        "submit",
        "score"
      ).contains(action)
    ) return exams.run(u, action, p);
    if (
      Set.of(
        "stats",
        "dashboard",
        "feedback",
        "resolve",
        "news",
        "countdown",
        "notice"
      ).contains(action)
    ) return reports.run(u, action, p);
    check(u.yes("admin"), "需要管理员权限");
    switch (action) {
      case "releaseNameBlock": {
        var student = db.get("user", p.req("id"));
        check(!student.yes("admin") && !student.yes("deleted") && permanent(student)
          && student.i("nameBlockCount") == p.i("nameBlockCount"), "封禁状态已变化，请刷新名单");
        db.save("user", student.add("nameBlocked", true, "releasedBlockCount", student.i("nameBlockCount")));
        return new D();
      }
      case "blockNames": {
        var ids = p.list("ids").stream().distinct().toList();
        check(!ids.isEmpty(), "请选择学生");
        var students = ids.stream().map(key -> db.get("user", key)).toList();
        for (var student : students) {
          check(!student.yes("admin") && !student.yes("pending") && !student.yes("disabled")
            && !student.yes("deleted") && !student.yes("nameBlocked") && !permanent(student),
            "仅可封禁正常使用中的学生账号，请刷新名单");
        }
        for (var student : students) {
          db.save("user", student.add("nameBlocked", true,
            "nameBlockCount", student.i("nameBlockCount") + 1, "nameBlockedAt", now));
        }
        return new D();
      }
      case "users":
        return items(
          db
            .all("user")
            .stream()
            .filter(x -> !x.yes("deleted"))
            .map(x -> info(x).add("nameBlockCount", x.i("nameBlockCount"), "nameBlockedAt", x.get("nameBlockedAt")))
            .toList()
        );
      case "createUser": {
        check(Roster.valid(p.s("studentId")), "学号格式不正确");
        check(account(p) == null, "学号已存在");
        check(!p.s("name").isEmpty(), "请填写真实姓名");
        organization(p);
        D student = Roster.pendingStudent(p).add("major", p.req("major"), "group", p.req("group"));
        return info(db.save("user", student));
      }
      case "importRoster":
      case "previewRoster":
        return Roster.apply(db, p.rows("rows"), action.equals("importRoster"));
      case "config":
        check(p.i("gift") >= 0 && p.i("rate") > 0, "配置无效");
        return db.save("config", p.pick("gift rate contact").add("id", "site"));
      case "credit": {
        var results = new ArrayList<D>();
        for (D row : p.rows("rows")) {
          String ref = "cash-" + row.req("ref");
          D who = account(row);
          String error =
            who == null
              ? "账号无效"
              : db.find("ledger", ref) != null
                ? "重复凭据"
                : row.i("amount") == 0 ||
                    who.i("balance") + (long) row.i("amount") < 0
                  ? "金额无效"
                  : "";
          if (error.isEmpty()) change(
            who,
            row.i("amount"),
            row.s("reason").isEmpty() ? "线下充值" : row.s("reason"),
            uid,
            ref
          );
          results.add(row.add("result", error.isEmpty() ? "成功" : error));
        }
        return items(results);
      }
      case "editUser": {
        D x = db.get("user", p.req("id"));
        check(!x.yes("admin"), "不可修改管理员");
        if (p.containsKey("group") || p.containsKey("major")) organization(p);
        if (p.containsKey("name")) check(
          !p.s("name").isEmpty(),
          "请填写真实姓名"
        );
        check(!x.yes("pending") || p.s("password").isEmpty(), "该学生尚未激活");
        if (p.yes("deleted")) p.add("disabled", true);
        if (p.yes("disabled")) x.put("epoch", id());
        x.putAll(p.pick("name major group disabled deleted"));
        db.save("user", x);
        return p.s("password").isEmpty()
          ? info(x)
          : new D("recovery", reset(x, p));
      }
      case "invite": {
        check(
          p.i("count") > 0 &&
            p.i("count") <= 100 &&
            p.i("uses") > 0 &&
            p.time("expires") > now,
          "数量、次数或有效期无效"
        );
        return items(
          IntStream.range(0, p.i("count"))
            .mapToObj(i ->
              db.save(
                "invite",
                p.pick("uses expires").add("total", p.i("uses"))
              )
            )
            .toList()
        );
      }
      case "invites":
        return items(db.all("invite"));
      case "group": {
        p.req("name");
        boolean major = p.req("type").equals("major");
        if (!major) check(
          db.get("group", p.req("parent")).s("type").equals("major"),
          "请选择专业"
        );
        if (!p.s("id").isEmpty()) {
          var g = db.get("group", p.s("id"));
          if (p.yes("remove")) {
            check(
              db
                .all("user")
                .stream()
                .noneMatch(x -> x.containsValue(g.s("id"))) &&
                db
                  .all("group")
                  .stream()
                  .noneMatch(x -> x.s("parent").equals(g.s("id"))) &&
                db.all("category").stream().noneMatch(c -> c.list("audience").contains(g.s("id"))),
              "仍有关联记录"
            );
            db.delete("group", g.s("id"));
            return new D();
          }
          return db.save("group", g.add("name", p.s("name")));
        }
        return db.save("group", p.pick("name type parent"));
      }
      default:
        throw new IllegalArgumentException();
    }
  }

  static D items(Object rows) {
    return new D("items", rows);
  }
}
