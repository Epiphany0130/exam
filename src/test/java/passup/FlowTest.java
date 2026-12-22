package passup;

import static org.junit.jupiter.api.Assertions.*;
import static passup.D.*;

import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(
  properties = {
    "spring.datasource.url=jdbc:h2:mem:pass;MODE=MySQL",
    "admin.password=demoPass123",
  }
)
@org.springframework.test.context.TestExecutionListeners(
  org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class
)
class FlowTest {

  @Autowired
  Api api;

  @Autowired
  Records db;

  @Autowired Study study;

  D admin, student;


  @Test
  void studentBanksRespectClassAndPrivateScope() throws Exception {
    var me = call(student, "me");
    var peer = new D("id", id(), "major", me.s("major"), "group", me.s("group"));
    var other = peer.pick("id major").add("group", id());
    var file = new org.springframework.mock.web.MockMultipartFile("file", "questions.xlsx", "",
      java.nio.file.Files.readAllBytes(java.nio.file.Path.of("web/public/questions.xlsx")));
    for (String scope : List.of("class", "private")) {
      var result = imports.studentBank(student.s("token"), "高数", scope, file);
      assertEquals(5, result.i("count"));
      var bank = db.get("category", result.s("id"));
      assertEquals(List.of(me.s("group")), bank.list("audience"));
      assertEquals(me.s("id"), bank.s("uploader"));
      assertTrue(study.allowed(me, bank));
      assertEquals(scope.equals("class"), study.allowed(peer, bank));
      assertFalse(study.allowed(other, bank));
      assertTrue(call(admin, "bank").rows("categories").contains(bank));
      assertEquals(5, call(student, "bank").rows("questions").stream()
        .filter(q -> q.s("subject").equals(result.s("id"))).count());
      if (scope.equals("private")) assertThrows(Exception.class, () ->
        call(admin, "category", "type", "subject", "id", result.s("id"),
          "name", "共享", "audience", List.of(other.s("group"))));
    }
    assertThrows(Exception.class, () -> imports.upload(student.s("token"), file));
  }

  D call(D user, String action, Object... pairs) {
    return api.run(user.s("token"), action, new D(pairs));
  }

  @BeforeEach
  void setup() {
    admin = call(
      new D(),
      "login",
      "studentId",
      "admin",
      "password",
      "demoPass123"
    );
    String major = call(admin, "group", "name", id(), "type", "major").s("id");
    String group = call(
      admin,
      "group",
      "name",
      id(),
      "type",
      "class",
      "parent",
      major
    ).s("id");
    String code = call(
      admin,
      "invite",
      "count",
      1,
      "uses",
      1,
      "expires",
      System.currentTimeMillis() + 60000
    )
      .rows("items")
      .getFirst()
      .s("id");
    D form = new D(
      "studentId",
      id(),
      "name",
      "小林",
      "password",
      "demoPass123",
      "group",
      group,
      "major",
      major,
      "code",
      code,
      "email",
      "a@b.cn"
    );
    student = api.run("", "register", form);
    assertThrows(Exception.class, () ->
      api.run("", "register", form.add("studentId", id()))
    );
  }

  @Test
  void realNameBlockRestrictsExistingAndNewSessionsUntilRenamed() {
    var me = call(student, "me");
    String uid = me.req("id");
    var ids = List.of(uid);
    assertThrows(Exception.class, () -> call(student, "blockNames", "ids", ids));
    assertThrows(Exception.class, () -> call(admin, "blockNames", "ids",
      List.of(uid, call(admin, "me").req("id"))));
    assertFalse(call(student, "me").yes("nameBlocked"));
    call(admin, "blockNames", "ids", ids);
    assertTrue(call(student, "me").yes("nameBlocked"));
    assertThrows(Exception.class, () -> api.user(student.req("token")));
    assertThrows(Exception.class, () -> call(admin, "blockNames", "ids", ids));
    for (String action : List.of("bank", "practice", "stats", "attempts", "ledger", "profile", "news")) {
      var error = assertThrows(org.springframework.web.server.ResponseStatusException.class,
        () -> call(student, action));
      assertEquals("请先修改真实姓名", error.getReason());
    }
    var other = call(new D(), "login", "studentId", me.req("studentId"), "password", "demoPass123");
    assertTrue(call(other, "me").yes("nameBlocked"));
    for (String name : List.of("", " 小 林 ", "123")) {
      assertThrows(Exception.class, () -> call(other, "correctName", "name", name));
    }
    call(other, "correctName", "name", "林晓", "admin", true, "group", "fake");
    var fixed = call(student, "me");
    assertEquals("林晓", fixed.req("name"));
    assertEquals(me.req("group"), fixed.req("group"));
    assertFalse(fixed.yes("admin"));
    call(other, "bank");
    assertThrows(Exception.class, () -> call(student, "correctName", "name", "任意"));
    var row = call(admin, "users").rows("items").stream()
      .filter(x -> uid.equals(x.s("id"))).findFirst().orElseThrow();
    assertEquals(1, row.i("nameBlockCount"));
    assertFalse(row.yes("nameBlocked"));
    call(admin, "blockNames", "ids", ids);
    assertTrue(call(student, "me").yes("permanent"));
    var again = call(new D(), "login", "studentId", me.req("studentId"), "password", "demoPass123");
    assertTrue(call(again, "me").yes("permanent"));
    assertThrows(Exception.class, () -> call(again, "correctName", "name", "李明"));
    assertThrows(Exception.class, () -> call(again, "releaseNameBlock", "id", uid, "nameBlockCount", 2));
    // Simulate a second rename accepted by the previous version.
    db.save("user", db.get("user", uid).add("nameBlocked", false));
    assertTrue(call(student, "me").yes("permanent"));
    assertThrows(Exception.class, () -> call(student, "bank"));
    call(admin, "releaseNameBlock", "id", uid, "nameBlockCount", 2);
    var restricted = call(student, "me");
    assertFalse(restricted.yes("permanent"));
    assertTrue(restricted.yes("renameAfterRelease"));
    assertThrows(Exception.class, () -> call(student, "bank"));
    var fresh = call(new D(), "login", "studentId", me.req("studentId"), "password", "demoPass123");
    assertThrows(Exception.class, () -> call(fresh, "stats"));
    assertThrows(Exception.class, () -> call(fresh, "correctName", "name", "林晓"));
    call(fresh, "correctName", "name", "林小晓");
    assertFalse(call(student, "me").yes("nameBlocked"));
    call(student, "bank");
    call(admin, "blockNames", "ids", ids);
    assertTrue(call(student, "me").yes("permanent"));
    assertThrows(Exception.class, () -> call(admin, "releaseNameBlock", "id", uid, "nameBlockCount", 2));
    call(admin, "editUser", "id", uid, "disabled", true);
    assertThrows(Exception.class, () -> call(student, "correctName", "name", "林小晓"));
  }

  @Test
  void P01() {
    assertEquals(30, call(student, "me").i("balance"));
    assertThrows(Exception.class, () -> call(student, "invite"));
    var u = call(student, "me");
    assertThrows(Exception.class, () ->
      call(
        student,
        "recover",
        "studentId",
        u.s("studentId"),
        "email",
        "a@b.cn",
        "password",
        "newPassword"
      )
    );
    call(
      student,
      "recover",
      "studentId",
      u.s("studentId"),
      "email",
      "a@b.cn",
      "password",
      "newPassword",
      "recovery",
      student.s("recovery")
    );
    assertThrows(Exception.class, () -> call(student, "me"));
  }

  @Test
  void classAndMajorAudience() {
    var me = call(student, "me");
    String sub = subject();
    String q = question(sub,"单选").req("id");
    call(student,"favorite","id",q);
    String round = call(student,"practice","mode","顺序","subject",sub).req("id");
    String other = call(admin,"group","type","class","parent",me.req("major"),"name",id()).req("id");
    call(admin,"category","type","subject","id",sub,"name","测试","audience",List.of(other));
    var bank = call(student,"bank");
    assertTrue(bank.rows("categories").isEmpty());
    assertTrue(bank.rows("questions").isEmpty());
    assertTrue(bank.list("favorite").isEmpty());
    assertThrows(Exception.class, () -> call(student,"resume","id",round));
    assertThrows(Exception.class, () -> call(student,"practice","mode","顺序","subject",sub));
    assertThrows(Exception.class, () -> call(student,"favorite","id",q));
    call(admin,"category","type","subject","id",sub,"name","测试","audience",List.of(me.req("major")));
    assertEquals(List.of(q),call(student,"bank").list("favorite"));
    call(admin,"category","type","subject","id",sub,"name","测试","audience",List.of());
    assertTrue(call(student,"bank").rows("categories").isEmpty());
  }

  String subject() {
    return call(admin, "category", "type", "subject", "name", id(), "audience", List.of(call(student,"me").req("group"))).s("id");
  }

  D question(String sub, String type) {
    return call(
      admin,
      "question",
      "subject",
      sub,
      "title",
      id(),
      "type",
      type,
      "level",
      "简单",
      "options",
      java.util.List.of("甲", "乙", "丙"),
      "answer",
      type.equals("多选") ? "AC" : "A"
    );
  }

  @Test
  void batchDeleteOnlySelectedQuestionsOfOneSubject() {
    String sub = subject();
    String a = question(sub, "单选").req("id");
    String b = question(sub, "多选").req("id");
    String keep = question(sub, "判断").req("id");
    String other = question(subject(), "填空").req("id");
    assertThrows(Exception.class, () -> call(student, "question", "remove", true,
      "subject", sub, "ids", List.of(a, b)));
    for (var ids : List.of(List.of(), List.of(a, other), List.of(a, id())))
      assertThrows(Exception.class, () -> call(admin, "question", "remove", true,
        "subject", sub, "ids", ids));
    assertEquals(2, call(admin, "question", "remove", true,
      "subject", sub, "ids", List.of(a, b, a)).i("deleted"));
    assertNull(db.find("question", a));
    assertNull(db.find("question", b));
    assertNotNull(db.find("question", keep));
    assertNotNull(db.find("question", other));
  }

  @Test
  void P02_P04_P05() {
    String sub = subject();
    var q = question(sub, "多选");
    for (int i = 0; i < 4; i++) {
      var r = call(
        student,
        "practice",
        "subject",
        sub,
        "mode",
        "顺序",
        "restart",
        true
      );
      assertFalse(r.rows("questions").getFirst().containsKey("answer"));
      for (int k = 0; k < 2; k++) call(
        student,
        "answer",
        "id",
        r.s("id"),
        "index",
        0,
        "value",
        i == 0 ? "A" : "CA"
      );
      assertEquals(i < 3 ? 1 : 0, call(student, "bank").list("wrong").size());
    }
    assertEquals(
      4,
      db
        .all("event")
        .stream()
        .filter(x -> x.s("question").equals(q.s("id")))
        .count()
    );
  }

  @Test
  void P06_P07_P08() {
    String sub = subject();
    question(sub, "单选");
    question(sub, "简答");
    var counts = new D("单选", 1, "简答", 1);
    var a = call(
      student,
      "mock",
      "subject",
      sub,
      "minutes",
      20,
      "counts",
      counts
    );
    assertFalse(a.rows("questions").getFirst().containsKey("answer"));
    var id = a.s("id");
    call(student, "save", "id", id, "values", java.util.List.of("A", "内容"));
    assertEquals("待自评", call(student, "submit", "id", id).s("state"));
    assertEquals(
      2,
      call(
        student,
        "score",
        "id",
        id,
        "scores",
        java.util.List.of(0, 1),
        "publish",
        true
      ).i("total")
    );
    assertEquals(2, call(student, "submit", "id", id).i("total"));
  }

  @Test
  void publishedExam() {
    String sub = subject();
    D q = question(sub, "简答");
    long now = System.currentTimeMillis();
    var paper = call(
      admin,
      "paper",
      "title",
      "期末",
      "published",
      true,
      "subject",
      sub,
      "open",
      now - 1,
      "close",
      now + 60000,
      "limit",
      1,
      "minutes",
      20,
      "questions",
      java.util.List.of(q.add("points", 3))
    );
    String key = call(student, "start", "id", paper.s("id")).s("id");
    assertEquals(key, call(student, "start", "id", paper.s("id")).s("id"));
    call(student, "submit", "id", key, "values", java.util.List.of("test"));
    assertThrows(Exception.class, () ->
      call(student, "score", "id", key, "scores", java.util.List.of(3))
    );
    assertThrows(Exception.class, () ->
      call(admin, "score", "id", key, "scores", java.util.List.of(4))
    );
    assertEquals(
      2,
      call(
        admin,
        "score",
        "id",
        key,
        "scores",
        java.util.List.of(2),
        "publish",
        true
      ).i("total")
    );
    assertThrows(Exception.class, () ->
      call(student, "start", "id", paper.s("id"))
    );
  }

  @Autowired
  Tutor tutor;

  @Test
  void P11() {
    String studentId = call(student, "me").s("studentId");
    String ref = id();
    for (int i = 0; i < 2; i++) call(
      admin,
      "credit",
      "rows",
      java.util.List.of(
        new D("studentId", studentId, "ref", ref, "amount", 250)
      )
    );
    assertEquals(280, call(student, "me").i("balance"));
    var q = question(subject(), "单选");
    var request = new D("ref", id(), "id", q.s("id"), "text", "讲一下");
    D r = tutor.reserve(student.s("token"), request);
    assertEquals(279, call(student, "me").i("balance"));
    tutor.finish(r, "", false, new D());
    tutor.finish(r, "", false, new D());
    assertEquals(280, call(student, "me").i("balance"));
    assertThrows(Exception.class, () ->
      tutor.reserve(student.s("token"), request)
    );
    assertEquals(2000, Tutor.limit(6000, 50, 1, 2));
    assertThrows(Exception.class, () -> Tutor.limit(10001, 50, 1, 2));
  }

  @Autowired
  Imports imports;

  @Test
  void P03() {
    String sub = subject();
    D q = question(sub, "单选");
    D copy = q
      .pick("subject title type options answer level")
      .add("ref", id(), "options", java.util.List.of("乙", "甲", "丙"));
    var body = new D("rows", java.util.List.of(copy));
    assertEquals(
      "重复",
      imports
        .confirm(admin.s("token"), body)
        .rows("items")
        .getFirst()
        .s("result")
    );
    copy.put("keep", true);
    assertEquals("请先生成解析", imports.confirm(admin.s("token"), body)
        .rows("items").getFirst().s("result"));
    copy.put("explanation", "答案依据");
    imports.confirm(admin.s("token"), body);
    imports.confirm(admin.s("token"), body);
    assertEquals(
      2,
      db
        .all("question")
        .stream()
        .filter(x -> x.s("subject").equals(sub))
        .count()
    );
  }

  @Test
  void P09_P12() {
    String sub = subject();
    var q = question(sub, "单选");
    String id = call(student, "practice", "mode", "顺序", "subject", sub).s(
      "id"
    );
    call(student, "answer", "id", id, "index", 0, "value", "B");
    assertEquals(1, call(student, "stats").rows("events").size());
    var f = call(
      student,
      "feedback",
      "question",
      q.s("id"),
      "text",
      "答案错误"
    );
    call(admin, "resolve", "id", f.s("id"), "result", "已修正");
    assertEquals(
      "已修正",
      call(student, "news").rows("feedback").getFirst().s("result")
    );
    assertThrows(Exception.class, () -> call(student, "dashboard"));
  }

  @Test
  void P03_readFiles() throws Exception {
    var out = new java.io.ByteArrayOutputStream();
    try (var doc = new org.apache.poi.xwpf.usermodel.XWPFDocument()) {
      doc.createParagraph().createRun().setText("test question");
      doc.write(out);
    }
    assertTrue(read("docx", out).s("original").contains("test question"));
    out.reset();
    try (var book = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
      book.createSheet().createRow(0).createCell(0).setCellValue("exercise");
      book.write(out);
    }
    assertTrue(read("xlsx", out).s("original").contains("exercise"));
    out.reset();
    try (var doc = new org.apache.pdfbox.pdmodel.PDDocument()) {
      doc.addPage(new org.apache.pdfbox.pdmodel.PDPage());
      doc.save(out);
    }
    assertTrue(
      read("pdf", out).list("pictures").getFirst().startsWith("data:image/jpeg")
    );
  }

  D read(String suffix, java.io.ByteArrayOutputStream out) throws Exception {
    return imports
      .read(
        new org.springframework.mock.web.MockMultipartFile(
          "file",
          "sample." + suffix,
          "application/octet-stream",
          out.toByteArray()
        )
      )
      .getFirst();
  }

  @Test
  void P07_expire() {
    String sub = subject();
    question(sub, "单选");
    D a = call(
      student,
      "mock",
      "minutes",
      1,
      "subject",
      sub,
      "counts",
      new D("单选", 1)
    );
    call(student, "save", "id", a.s("id"), "values", java.util.List.of("A"));
    db.save(
      "attempt",
      db.get("attempt", a.s("id")).add("end", System.currentTimeMillis() - 1000)
    );
    var late = call(
      student,
      "save",
      "id",
      a.s("id"),
      "values",
      java.util.List.of("B")
    );
    assertEquals(1, late.i("total"));
  }

  @Test
  void P11_concurrent() throws Exception {
    String studentId = call(student, "me").s("studentId");
    call(
      admin,
      "credit",
      "rows",
      java.util.List.of(
        new D("studentId", studentId, "ref", id(), "amount", -29)
      )
    );
    String q = question(subject(), "单选").s("id");
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      java.util.concurrent.Callable<Boolean> ask = () -> {
        try {
          tutor.reserve(
            student.s("token"),
            new D("id", q, "ref", id(), "text", "讲题")
          );
          return true;
        } catch (org.springframework.web.server.ResponseStatusException ex) {
          return false;
        }
      };
      var results = executor.invokeAll(java.util.List.of(ask, ask));
      assertNotEquals(results.getFirst().get(), results.getLast().get());
      assertEquals(0, call(student, "me").i("balance"));
    }
  }

  @Test
  void noTutorInExam() {
    String sub = subject();
    question(sub, "单选");
    D outside = question(subject(), "判断");
    call(
      student,
      "mock",
      "minutes",
      5,
      "subject",
      sub,
      "counts",
      new D("单选", 1)
    );
    assertThrows(
      org.springframework.web.server.ResponseStatusException.class,
      () ->
        tutor.reserve(
          student.s("token"),
          new D("ref", id(), "id", outside.s("id"), "text", "讲一下")
        )
    );
  }

  @Test
  void singleUseInvitation() throws Exception {
    var profile = call(student, "me");
    String code = call(
      admin,
      "invite",
      "count",
      1,
      "uses",
      1,
      "expires",
      System.currentTimeMillis() + 60000
    )
      .rows("items")
      .getFirst()
      .s("id");
    try (var executor = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      java.util.concurrent.Callable<Boolean> register = () -> {
        try {
          call(
            new D(),
            "register",
            "studentId",
            id(),
            "password",
            "Passup123",
            "name",
            "同学",
            "email",
            "test@example.com",
            "group",
            profile.s("group"),
            "major",
            profile.s("major"),
            "code",
            code
          );
          return true;
        } catch (org.springframework.web.server.ResponseStatusException e) {
          return false;
        }
      };
      var results = executor.invokeAll(java.util.List.of(register, register));
      assertNotEquals(results.getFirst().get(), results.getLast().get());
      assertEquals(0, db.get("invite", code).i("uses"));
    }
  }

  @Test
  void memorizeJudgmentsByAnswerWithSeparatePositions() {
    String sub = subject();
    question(sub, "单选");
    question(sub, "判断");
    question(sub, "判断");
    var incorrect = question(sub, "判断");
    db.save("question", incorrect.add("answer", "B"));
    var args = new D("subject", sub, "mode", "背题");
    var all = api.run(student.req("token"), "practice", args);
    assertEquals(4, all.rows("questions").size());
    var yes = api.run(student.req("token"), "practice", args.add("judgmentAnswer", "A"));
    assertEquals(2, yes.rows("questions").size());
    for (var q : yes.rows("questions")) {
      assertEquals("判断", q.s("type"));
      assertEquals("A", q.s("answer"));
    }
    call(student, "position", "id", yes.req("id"), "index", 1);
    var no = api.run(student.req("token"), "practice", args.add("judgmentAnswer", "B"));
    assertEquals(List.of(incorrect.req("id")), no.rows("questions").stream().map(q -> q.req("id")).toList());
    assertEquals(args, parse(encode(call(student, "bank").get("practiceSettings"))).get(sub));
    var resumed = api.run(student.req("token"), "practice", args.add("judgmentAnswer", "A"));
    assertEquals(yes.req("id"), resumed.req("id"));
    assertEquals(1, resumed.i("index"));
    assertEquals(all.req("id"), api.run(student.req("token"), "practice", args.add("judgmentAnswer", "")).req("id"));
    var drill = call(student, "practice", "subject", sub, "mode", "顺序", "type", "判断", "judgmentAnswer", "B");
    assertEquals(3, drill.rows("questions").size());
    assertTrue(drill.rows("questions").stream().noneMatch(q -> q.containsKey("answer")));
  }

  @Test
  void oldRoundsShowNewExplanationsOnlyWhenAnswersAreVisible() {
    String sub = subject();
    D q = question(sub, "单选");
    D back = call(student, "practice", "mode", "背题", "subject", sub);
    D drill = call(student, "practice", "mode", "顺序", "subject", sub);
    db.save("question", q.add("explanation", "新知识点"));
    D reopened = call(student, "practice", "mode", "背题", "subject", sub);
    assertEquals(back.s("id"), reopened.s("id"));
    assertEquals("新知识点", reopened.rows("questions").getFirst().s("explanation"));
    D hidden = call(student, "resume", "id", drill.s("id")).rows("questions").getFirst();
    assertFalse(hidden.containsKey("explanation"));
    D answered = call(student, "answer", "id", drill.s("id"), "index", 0, "value", "A");
    assertEquals("新知识点", answered.rows("questions").getFirst().s("explanation"));
    db.save("question", q.add("answer", "B", "explanation", "另一版本"));
    D original = call(student, "position", "id", back.s("id"), "index", 0)
      .rows("questions").getFirst();
    assertEquals("A", original.s("answer"));
    assertTrue(original.s("explanation").isEmpty());
  }

  @Test
  void randomPracticeShufflesChoicesAndKeepsOriginalGrading() {
    String sub = subject();
    question(sub, "单选");
    question(sub, "多选");
    question(sub, "判断");
    call(student, "profile", "shuffle", false);
    var sequential = call(student, "practice", "mode", "顺序", "subject", sub);
    assertEquals(List.of("0", "1", "2"), sequential.rows("questions").getFirst().list("order"));
    var round = call(student, "practice", "mode", "随机", "subject", sub);
    var qs = round.rows("questions");
    var changed = new java.util.HashSet<String>();
    for (int n = 0; n < 32 && changed.size() < 2; n++) {
      for (var item : qs)
        if (item.s("type").endsWith("选") && !item.list("order").equals(List.of("0", "1", "2")))
          changed.add(item.s("type"));
      if (changed.size() < 2) {
        round = call(student, "practice", "mode", "随机", "subject", sub, "restart", true);
        qs = round.rows("questions");
      }
    }
    assertEquals(java.util.Set.of("单选", "多选"), changed);
    for (int i = 0; i < qs.size(); i++) {
      var q = qs.get(i);
      var order = q.list("order");
      if (q.s("type").equals("判断")) assertEquals(List.of("0", "1"), order);
      else {
        assertEquals(List.of("0", "1", "2"), order.stream().sorted().toList());
      }
      var result = call(student, "answer", "id", round.req("id"), "index", i,
        "value", q.s("type").equals("多选") ? "CA" : "A");
      assertTrue(result.rows("questions").get(i).yes("right"));
    }
    var again = call(student, "practice", "mode", "随机", "subject", sub);
    assertEquals(round.req("id"), again.req("id"));
    for (int i = 0; i < qs.size(); i++) {
      var resumed = again.rows("questions").get(i);
      assertEquals(qs.get(i).req("id"), resumed.req("id"));
      assertEquals(qs.get(i).list("order"), resumed.list("order"));
    }
  }

  @Test
  void continueLastFilteredPracticePerSubject() {
    String sub = subject();
    for (int i = 0; i < 3; i++) {
      var item = question(sub, "单选");
      call(student, "favorite", "id", item.req("id"));
    }
    var all = call(student, "practice", "subject", sub, "mode", "顺序");
    var args = new D("subject", sub, "mode", "随机", "type", "单选",
      "level", "简单", "list", "favorite");
    var round = api.run(student.req("token"), "practice", args);
    call(student, "position", "id", round.req("id"), "index", 1);
    var bank = call(student, "bank");
    assertEquals(sub, bank.req("lastSubject"));
    assertEquals(args, parse(encode(bank.get("practiceSettings"))).get(sub));
    var resumed = api.run(student.req("token"), "practice", args.add("chapter", ""));
    assertEquals(round.req("id"), resumed.req("id"));
    assertEquals(1, resumed.i("index"));
    assertEquals(round.rows("questions"), resumed.rows("questions"));
    call(student, "favorite", "id", round.rows("questions").getFirst().req("id"));
    var shorter = api.run(student.req("token"), "practice", args);
    assertEquals(2, shorter.rows("questions").size());
    assertEquals(round.rows("questions").get(1), shorter.rows("questions").get(shorter.i("index")));
    assertEquals(all.req("id"), call(student, "practice", "subject", sub,
      "mode", "顺序", "list", "").req("id"));
    assertNotEquals(round.req("id"), api.run(student.req("token"), "practice",
      args.add("restart", true)).req("id"));
  }

  @Test
  void blankMatchesAlternativesAndRegradesOneEvent() {
    String sub = subject();
    var q = question(sub, "填空");
    db.save("question", q.add("answer", "甲乙； 乙甲 ;ABC"));
    assertTrue(Study.matchesBlank("甲乙", "甲乙"));
    assertTrue(Study.matchesBlank("甲乙;ABC", "ABC"));
    assertFalse(Study.matchesBlank("甲乙；", "甲"));
    assertFalse(Study.matchesBlank("甲乙", "乙甲"));
    String id = call(student, "practice", "subject", sub, "mode", "顺序").req("id");
    var result = call(student, "answer", "id", id, "index", 0, "value", "乙甲");
    assertTrue(result.rows("questions").getFirst().yes("right"));
    call(student, "answer", "id", id, "index", 0, "right", false);
    assertEquals(List.of(q.req("id")), call(student, "bank").list("wrong"));
    for (int i = 0; i < 2; i++) call(student, "answer", "id", id, "index", 0, "right", true);
    var events = call(student, "stats").rows("events");
    assertEquals(1, events.size());
    assertTrue(events.getFirst().yes("right"));
    assertTrue(call(student, "bank").list("wrong").isEmpty());
    assertTrue(call(student, "resume", "id", id).rows("questions").getFirst().yes("right"));
  }

  @Test
  void wrongAnswerNotVisibleToOthers() {
    String sub = subject();
    question(sub, "填空");
    D r = call(student, "practice", "mode", "随机", "subject", sub);
    var a = call(student, "answer", "id", r.s("id"), "value", "B", "index", 0);
    assertEquals(false, a.rows("questions").getFirst().get("right"));
    assertThrows(Exception.class, () -> call(admin, "resume", "id", r.s("id")));
    call(student, "answer", "id", r.s("id"), "index", 0, "right", false);
    assertEquals(1, call(student, "bank").list("wrong").size());
  }

  @Test
  void readdingDeletedStudentPreservesAccountAndInvalidatesOldSession() {
    D me = call(student, "me");
    String uid = me.req("id");
    D form = me.pick("studentId major group").add("name", "林晓");
    call(admin, "editUser", "id", uid, "disabled", true);
    assertThrows(Exception.class, () -> api.run(admin.req("token"), "createUser", form));
    call(admin, "editUser", "id", uid, "deleted", true);
    D restored = api.run(admin.req("token"), "createUser", form);
    assertEquals(uid, restored.req("id"));
    assertEquals("林晓", restored.s("name"));
    assertEquals(me.i("balance"), restored.i("balance"));
    assertFalse(db.get("user", uid).yes("deleted"));
    assertThrows(Exception.class, () -> call(student, "me"));
    D login = call(new D(), "login", "studentId", me.req("studentId"), "password", "demoPass123");
    assertEquals(uid, call(login, "me").req("id"));
    assertThrows(Exception.class, () -> api.run(admin.req("token"), "createUser", form));
  }

  @Test
  void rosterOnlyRestoresPendingStudentOnConfirmation() {
    D form = call(student, "me").pick("major group").add("name", "林晓", "studentId", "Restore01");
    String uid = api.run(admin.req("token"), "createUser", form).req("id");
    call(admin, "editUser", "id", uid, "deleted", true);
    var rows = List.of(new D("studentId", "restore01"));
    assertEquals("待恢复", call(admin, "previewRoster", "rows", rows).rows("items").getFirst().s("result"));
    assertTrue(db.get("user", uid).yes("deleted"));
    assertEquals("已恢复", call(admin, "importRoster", "rows", rows).rows("items").getFirst().s("result"));
    D restored = db.get("user", uid);
    assertTrue(restored.yes("pending"));
    assertFalse(restored.yes("disabled"));
    assertEquals(form, restored.pick("major group name studentId"));
    assertTrue(call(new D(), "login", "studentId", "Restore01", "password", "Restore01").containsKey("setupToken"));
  }

  @Test
  void manualStudentRequiresActivationBeforeLogin() {
    String no = "0012345678";
    var form = call(student, "me").pick("major group").add("name", "林晓", "studentId", no);
    var created = api.run(admin.req("token"), "createUser", form);
    assertTrue(created.yes("pending"));
    assertEquals(0, created.i("balance"));
    assertFalse(db.get("user", created.req("id")).containsKey("password"));
    assertThrows(Exception.class, () -> api.run(admin.req("token"), "createUser", form));
    var ticket = call(new D(), "login", "studentId", no, "password", no);
    assertFalse(ticket.containsKey("token"));
    form.add("setupToken", ticket.req("setupToken"), "email", "test@example.com", "password", no);
    assertThrows(Exception.class, () -> api.run("", "activate", form));
    var active = api.run("", "activate", form.add("password", "changed123"));
    var me = call(active, "me");
    assertFalse(me.yes("pending"));
    assertEquals(30, me.i("balance"));
    assertThrows(Exception.class, () -> call(new D(), "login", "studentId", no, "password", no));
  }

  @Test
  void rosterNameMustMatchBeforeActivation() {
    String no = "008891";
    call(admin, "importRoster", "rows", List.of(new D("studentId", no, "name", "王明")));
    var ticket = call(new D(), "login", "studentId", no, "password", no);
    assertFalse(ticket.containsKey("name"));
    var form = call(student, "me").pick("major group").add(
      "studentId", no, "setupToken", ticket.req("setupToken"), "password", "student888",
      "email", "wang@example.com", "name", "昵称");
    var failure = assertThrows(org.springframework.web.server.ResponseStatusException.class,
      () -> api.run("", "activate", form));
    assertTrue(failure.getReason().contains("姓名与导入名单不一致"));
    assertFalse(failure.getReason().contains("王明"));
    assertTrue(api.account(form).yes("pending"));
    assertEquals(0, api.account(form).i("balance"));
    var activated = api.run("", "activate", form.add("name", "王明"));
    assertEquals("王明", call(activated, "me").req("name"));
  }

  @Test
  void rosterCreatesAndReusesClassesOnlyForNewStudents() {
    String major = call(admin, "group", "type", "major", "name", "计算机科学与技术").req("id");
    String group = call(admin, "group", "type", "class", "parent", major, "name", "计科本 2401").req("id");
    var rows = List.of(
      new D("studentId", "rosterA", "majorName", "计算机科学", "className", "计科本2401"),
      new D("studentId", "rosterB", "majorName", "工业设计", "className", "一班"),
      new D("studentId", "rosterC", "majorName", "工业设计", "className", "一班"),
      new D("studentId", "rosterD", "majorName", "计算机科学与技术", "className", "一班"),
      new D("studentId", "rosterD", "majorName", "重复"),
      new D("studentId", "!", "majorName", "无效"),
      new D("studentId", "rosterE", "majorName", "物联网"),
      new D("studentId", "rosterF", "className", "孤立班级")
    );
    int before = db.all("group").size();
    call(admin, "previewRoster", "rows", rows);
    assertEquals(before, db.all("group").size());
    call(admin, "importRoster", "rows", rows);
    call(admin, "importRoster", "rows", rows);
    assertEquals(before + 4, db.all("group").size());
    var users = new java.util.HashMap<String, D>();
    for (var u : db.all("user")) users.put(Api.number(u), u);
    assertEquals(group, users.get("rosterA").req("group"));
    var b = users.get("rosterB");
    assertTrue(b.yes("pending"));
    assertEquals("工业设计", db.get("group", b.req("major")).req("name"));
    assertEquals(b.req("major"), db.get("group", b.req("group")).req("parent"));
    assertEquals(b.req("group"), users.get("rosterC").req("group"));
    assertNotEquals(b.req("group"), users.get("rosterD").req("group"));
    assertEquals(major, users.get("rosterD").req("major"));
    assertEquals("物联网", db.get("group", users.get("rosterE").req("major")).req("name"));
    assertFalse(users.get("rosterF").containsKey("group"));
  }

  @Test
  void P01_roster() {
    var me = call(student, "me");
    String no = "00123456";
    var rows = List.of(new D("studentId", no), new D("studentId", no), me);
    assertThrows(Exception.class, () ->
      call(student, "importRoster", "rows", rows)
    );
    var report = call(admin, "importRoster", "rows", rows).rows("items");
    assertEquals("已导入", report.get(0).s("result"));
    assertTrue(report.get(1).s("result").contains("重复"));
    assertTrue(report.get(2).s("result").contains("已存在"));
    var initial = call(new D(), "login", "studentId", no, "password", no);
    assertFalse(initial.containsKey("token"));
    assertThrows(Exception.class, () ->
      api.run(initial.req("setupToken"), "bank", new D())
    );
    var form = me
      .pick("major group name")
      .add(
        "studentId",
        no,
        "setupToken",
        initial.req("setupToken"),
        "password",
        "newPass998"
      );
    assertThrows(Exception.class, () -> api.run("", "activate", form));
    form.add("email", "lin@example.com", "password", no);
    assertThrows(Exception.class, () -> api.run("", "activate", form));
    form.add("password", "newPass998");
    var activated = api.run("", "activate", form);
    assertEquals(30, call(activated, "me").i("balance"));
    assertEquals(no, call(activated, "me").s("studentId"));
    assertThrows(Exception.class, () -> api.run("", "activate", form));
    assertThrows(Exception.class, () ->
      call(new D(), "login", "studentId", no, "password", no)
    );
    assertThrows(Exception.class, () ->
      call(activated, "profile", "old", "newPass998", "email", "")
    );
  }

  @Test
  void excelRosterKeepsZeros() throws Exception {
    for (org.apache.poi.ss.usermodel.Workbook book : List.of(
      new org.apache.poi.xssf.usermodel.XSSFWorkbook(),
      new org.apache.poi.hssf.usermodel.HSSFWorkbook()
    )) {
      try (book; var bytes = new java.io.ByteArrayOutputStream()) {
        var sheet = book.createSheet();
        sheet.createRow(0).createCell(0).setCellValue("学号");
        sheet.createRow(1).createCell(0).setCellValue("000018");
        book.write(bytes);
        String ext =
          book instanceof org.apache.poi.xssf.usermodel.XSSFWorkbook
            ? "xlsx"
            : "xls";
        var file = new org.springframework.mock.web.MockMultipartFile(
          "file",
          "名单." + ext,
          "application/octet-stream",
          bytes.toByteArray()
        );
        var rows = Roster.read(file);
        assertEquals("000018", rows.getFirst().s("studentId"));
        assertEquals(
          "待导入",
          call(admin, "previewRoster", "rows", rows)
            .rows("items")
            .getFirst()
            .s("result")
        );
        assertTrue(
          call(admin, "users")
            .rows("items")
            .stream()
            .noneMatch(x -> x.s("studentId").equals("000018"))
        );
      }
    }
  }

  @Test
  void registrationRequiresEveryField() {
    var form = call(student, "me")
      .pick("major group name")
      .add(
        "studentId",
        "010987",
        "email",
        "student@example.com",
        "password",
        "goodPassword",
        "code",
        call(
          admin,
          "invite",
          "count",
          1,
          "uses",
          1,
          "expires",
          System.currentTimeMillis() + 60000
        )
          .rows("items")
          .getFirst()
          .s("id")
      );
    for (var field : form.keySet()) {
      var incomplete = parse(encode(form));
      incomplete.remove(field);
      assertThrows(
        org.springframework.web.server.ResponseStatusException.class,
        () -> api.run("", "register", incomplete)
      );
    }
    assertTrue(api.run("", "register", form).containsKey("token"));
  }

  @Test
  void challengeReviewsBeforeAnyoneJoins() {
    String sub = subject();
    D q = question(sub, "多选");
    String code = call(student, "challenge", "subject", sub).req("id");
    D result = call(student, "finishPK", "id", code, "answers", List.of("A"));
    assertFalse(result.containsKey("result"));
    D wrong = result.rows("mistakes").getFirst();
    assertEquals("A", wrong.req("mine"));
    assertEquals("AC", wrong.req("answer"));
    assertEquals(List.of(q.req("id")), call(student, "bank").list("wrong"));
  }

  @Autowired Races races;

  @Test
  void liveMistakesArePrivateAndRecordedOnceBeforeSettlement() {
    String sub = subject();
    var qs = java.util.stream.IntStream.range(0, 10)
      .mapToObj(i -> question(sub, "单选")).toList();
    var room = new Races.Room(id(), "竞速", qs, 1);
    room.start = 2;
    var a = new Races.Player(call(student, "me"), null);
    var b = new Races.Player(new D("id", id()), null);
    room.players.addAll(List.of(a, b));
    for (int i = 0; i < 10; i++) {
      assertFalse(room.view(a, 3).containsKey("mistakes"));
      a.answer(new D("index", i, "answer", i == 0 ? "B" : "A"), qs, i + 1);
    }
    races.publish(room, 15);
    assertFalse(room.finished(15));
    assertFalse(room.view(b, 15).containsKey("mistakes"));
    assertEquals(1, room.view(a, 15).rows("mistakes").size());
    String key = qs.getFirst().req("id");
    assertEquals(List.of(key), call(student, "bank").list("wrong"));
    races.publish(room, 16);
    races.publish(room, 180002);
    assertEquals(1, study.mark(a.uid, key).rows("recent").size());
  }

  @Test
  void duelAndCountdown() {
    String sub = subject();
    question(sub, "多选");
    D start = call(student, "challenge", "subject", sub);
    String code = start.req("id");
    assertFalse(start.rows("questions").getFirst().containsKey("answer"));
    assertEquals(
      start.time("start"),
      call(student, "joinPK", "id", code).time("start")
    );
    D host = student;
    setup();
    assertThrows(Exception.class, () -> call(student, "joinPK", "id", code));
    call(host, "finishPK", "id", code, "answers", List.of("CA"));
    assertThrows(Exception.class, () ->
      call(host, "finishPK", "id", code, "answers", List.of("A"))
    );
    assertThrows(Exception.class, () -> call(student,"joinPK","id",code));
    call(admin,"category","type","subject","name","共享","id",sub,"audience",List.of(call(host,"me").req("group"),call(student,"me").req("major")));
    call(student, "joinPK", "id", code);
    assertEquals(
      "负",
      call(student, "finishPK", "id", code, "answers", List.of("A")).s("result")
    );
    assertEquals(
      "胜",
      call(host, "arena").rows("items").getFirst().s("result")
    );
    long at = System.currentTimeMillis() + 60000;
    assertThrows(Exception.class, () ->
      call(student, "countdown", "title", "期末", "at", at)
    );
    var c = call(admin, "countdown", "title", "期末", "at", at);
    assertTrue(call(student, "news").rows("countdowns").contains(c));
    call(admin, "countdown", "id", c.s("id"), "remove", true);
    assertFalse(call(student, "news").rows("countdowns").contains(c));
  }
}
