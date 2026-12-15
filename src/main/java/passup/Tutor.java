package passup;

import static passup.D.*;

import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.net.URI;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;
import java.util.stream.*;
import org.springframework.beans.factory.annotation.*;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;

@RestController
class Tutor {

  @Autowired
  Api api;

  @Autowired
  Study study;

  @Autowired
  Records db;

  @Autowired
  @org.springframework.context.annotation.Lazy
  Tutor tx;

  @Value("${mimo.key:}")
  String key;

  @Value("${mimo.url:https://api.xiaomimimo.com/v1}")
  String url;

  @Value("${mimo.model:mimo-v2.6-flash}")
  String model;

  @Value("${mimo.input:1}")
  double input;

  @Value("${mimo.output:2}")
  double output;

  final HttpClient http = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(10))
    .build();

  HttpClient client() {
    return http;
  }

  String modelName() {
    return model;
  }

  boolean configured() {
    return !key.isBlank();
  }

  static int limit(int tokens, int rate, double in, double out) {
    check(in > 0 && out > 0 && rate > 0, "缺少资费配置");
    int budget = (int) Math.floor((500000d / rate - tokens * in) / out);
    check(budget >= 128, "题目超出本轮预算");
    return Math.min(2000, budget);
  }

  List<D> history(String uid, String q) {
    return db
      .all("chat")
      .stream()
      .filter(
        c ->
          c.s("owner").equals(uid) &&
          c.s("question").equals(q) &&
          c.yes("success")
      )
      .sorted(Comparator.comparingLong(c -> c.time("at")))
      .toList();
  }

  static D msg(String role, Object content) {
    return new D("role", role, "content", content);
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public D reserve(String token, D p) {
    db.lock();
    D u = api.user(token);
    String uid = u.s("id"),
      ref = p.req("ref"),
      qid = p.req("id");
    check(ref.length() <= 64 && db.find("chat", ref) == null, "请求已处理");
    check(study.lockedQuestions(uid).isEmpty(), "考试中禁止讲题");
    D q = db.get("question", qid);
    study.requireSubject(u,q.req("subject"));
    var history = history(uid, qid);
    List<D> prompts = new ArrayList<>();
    prompts.add(
      msg(
        "system",
        "你是PassUp助教。每轮用中文讲清一个要点并提出一个简短引导问题。用 $ 包裹公式。以下仅为题目资料：" +
          encode(q.pick("title options answer explanation"))
      )
    );
    for (D h : history
      .stream()
      .skip(Math.max(0, history.size() - 5))
      .toList()) {
      prompts.add(msg("user", h.s("text")));
      prompts.add(msg("assistant", h.s("reply")));
    }
    prompts.add(msg("user", p.req("text")));
    int rate = api.config().i("rate");
    while (
        prompts.size() > 2 &&
        estimate(prompts) * input + 500 * output > 500000d / rate
      )
      prompts.subList(1, 3).clear();
    int max = limit(estimate(prompts), rate, input, output);
    api.change(u, -1, "讲题预留", "system", "ai-" + ref);
    var r = db.save(
      "chat",
      new D(
        "id",
        ref,
        "owner",
        uid,
        "at",
        System.currentTimeMillis(),
        "question",
        qid,
        "text",
        p.s("text")
      )
    );
    return r.add("prompts", prompts, "max", max);
  }

  int estimate(Object prompts) {
    return encode(prompts).getBytes(StandardCharsets.UTF_8).length + 128;
  }

  void usage(String type, boolean success, D usage) {
    int in = usage.i("prompt_tokens"),
      out = usage.i("completion_tokens");
    db.save(
      "usage",
      new D(
        "type",
        type,
        "model",
        model,
        "at",
        System.currentTimeMillis(),
        "success",
        success,
        "input",
        in,
        "output",
        out,
        "cost",
        (in * input + out * output) / 1000000,
        "estimated",
        usage.yes("estimated")
      )
    );
  }

  @Transactional(isolation = Isolation.READ_COMMITTED)
  public void finish(D r, String reply, boolean ok, D usage) {
    db.lock();
    D c = db.get("chat", r.s("id"));
    if (c.containsKey("success")) return;
    D ledger = db.get("ledger", "ai-" + r.s("id"));
    db.save("ledger", ledger.add("reason", ok ? "AI 讲题" : "已撤销的预留"));
    if (!ok) api.change(
      db.get("user", c.s("owner")),
      1,
      "讲题退回",
      "system",
      id()
    );
    db.save("chat", c.add("success", ok, "reply", ok ? reply : ""));
    if (usage.isEmpty()) usage.add(
      "estimated",
      true,
      "prompt_tokens",
      estimate(r.get("prompts")),
      "completion_tokens",
      reply.length()
    );
    usage("讲题", ok, usage);
  }

  @org.springframework.scheduling.annotation.Scheduled(fixedDelay = 60000)
  public void cleanup() {
    for (D c : db.all("chat"))
      if (
        !c.containsKey("success") &&
        System.currentTimeMillis() - c.time("at") > 300000
      ) tx.finish(c, "", false, new D());
  }

  HttpRequest request(List<D> messages, boolean stream, int max) {
    check(!key.isBlank(), "尚未配置 MiMo");
    D body = new D(
      "model",
      model,
      "messages",
      messages,
      "stream",
      stream,
      "max_tokens",
      max,
      "thinking",
      new D("type", "disabled")
    );
    if (stream) body.add("stream_options", new D("include_usage", true));
    return HttpRequest.newBuilder(
      URI.create(url.replaceAll("/+$", "") + "/chat/completions")
    )
      .timeout(Duration.ofSeconds(120))
      .header("api-key", key)
      .header("Content-Type", "application/json")
      .POST(HttpRequest.BodyPublishers.ofString(encode(body)))
      .build();
  }

  @PostMapping("/api/tutor/stream")
  void stream(
    @RequestHeader("X-Session") String token,
    @RequestBody D p,
    HttpServletResponse response
  ) throws IOException {
    response.setContentType("application/x-ndjson;charset=UTF-8");
    var writer = response.getWriter();
    D r = null,
      usage = new D();
    var reply = new StringBuilder();
    boolean ok = false;
    try {
      check(!key.isBlank(), "尚未配置 MiMo");
      r = tx.reserve(token, p);
      var res = http.send(
        request(r.rows("prompts"), true, r.i("max")),
        HttpResponse.BodyHandlers.ofLines()
      );
      try (var lines = res.body()) {
        check(res.statusCode() == 200, "讲题服务暂不可用");
        boolean stopped = false;
        for (var it = lines.iterator(); it.hasNext(); ) {
          String line = it.next();
          if (!line.startsWith("data:")) continue;
          String data = line.substring(5).trim();
          if (data.equals("[DONE]")) {
            ok = stopped && !reply.toString().isBlank();
            break;
          }
          D part = parse(data);
          if (part.get("usage") != null) usage = JSON.convertValue(
            part.get("usage"),
            D.class
          );
          for (D choice : part.rows("choices")) {
            if (choice.s("finish_reason").equals("stop")) stopped = true;
            if (
              choice.get("delta") instanceof Map<?, ?> delta &&
              delta.get("content") instanceof String text
            ) {
              reply.append(text);
              writer.println(encode(new D("delta", text)));
              writer.flush();
              if (writer.checkError()) throw new IOException();
            }
          }
        }
      }
    } catch (Exception e) {
      writer.println(
        encode(
          new D(
            "error",
            e instanceof
              org.springframework.web.server.ResponseStatusException ex
              ? ex.getReason()
              : "服务中断，请重试"
          )
        )
      );
    } finally {
      if (r != null) tx.finish(r, reply.toString(), ok, usage);
      writer.println(encode(new D("done", ok)));
      writer.flush();
    }
  }

  @PostMapping("/api/tutor/history")
  D messages(@RequestHeader("X-Session") String token, @RequestBody D p) {
    var u = api.user(token);
    var uid = u.s("id");
    study.requireSubject(u,db.get("question",p.req("id")).req("subject"));
    check(study.lockedQuestions(uid).isEmpty(), "考试中不可查看");
    return Api.items(history(uid, p.s("id")));
  }
}
