package passup;

import static passup.D.*;

import java.util.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.socket.*;
import org.springframework.web.socket.config.annotation.*;
import org.springframework.web.socket.handler.*;

@Configuration
@EnableWebSocket
class RaceConfig implements WebSocketConfigurer {

  private final Races races;

  RaceConfig(Races races) {
    this.races = races;
  }

  public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
    registry
      .addHandler(races, "/api/ws/race")
      .setAllowedOrigins("https://richardgu.xyz", "https://www.richardgu.xyz");
  }
}

@Component
class Races extends TextWebSocketHandler {

  static final long MS_PER_QUESTION = 18000;
  final Api api;
  final Duels duels;
  final Map<String, Room> rooms = new HashMap<>();

  Races(Api api, Duels duels) {
    this.api = api;
    this.duels = duels;
  }

  static class Player {

    final String uid, name;
    WebSocketSession socket;
    boolean ready, recorded;
    final List<D> mistakes = new ArrayList<>();
    int count, score;
    long ms;

    Player(D u, WebSocketSession socket) {
      uid = u.req("id");
      name = u.s("name");
      this.socket = socket;
    }

    void answer(D p, List<D> questions, long elapsed) {
      check(elapsed >= 0 && elapsed < questions.size() * MS_PER_QUESTION, "当前不可答题");
      check(count < questions.size() && p.i("index") == count, "题目已更新");
      D q = questions.get(count);
      String answer = Study.normalized(p.req("answer"));
      check(
        !answer.isEmpty() &&
          answer.chars().distinct().count() == answer.length() &&
          answer
            .chars()
            .allMatch(c -> c >= 65 && c < 65 + q.list("options").size()) &&
          (q.s("type").equals("多选") || answer.length() == 1),
        "选项无效"
      );
      if (Study.correct(q, answer)) score++;
      else mistakes.add(Duels.mistake(q, count, answer));
      if (++count == questions.size()) ms = elapsed;
    }
  }

  static class Room {

    final String code, title;
    final long created, limit;
    final List<D> questions;
    final List<Player> players = new ArrayList<>();
    long start;

    Room(String code, String title, List<D> questions, long now) {
      this.code = code;
      this.title = title;
      this.questions = questions;
      limit = questions.size() * MS_PER_QUESTION;
      created = now;
    }

    Player find(String uid) {
      return players
        .stream()
        .filter(x -> x.uid.equals(uid))
        .findFirst()
        .orElse(null);
    }

    boolean finished(long now) {
      return (
        start > 0 &&
        (now >= start + limit || players.stream().allMatch(x -> x.count == questions.size()))
      );
    }

    D result() {
      Player a = players.get(0),
        b = players.get(1);
      return new D(
        "id",
        "live-" + code + "-" + created,
        "title",
        title,
        "count",
        questions.size(),
        "at",
        start,
        "host",
        a.uid,
        "hostName",
        a.name,
        "hostScore",
        a.score,
        "hostMs",
        a.count == questions.size() ? a.ms : limit,
        "guest",
        b.uid,
        "guestName",
        b.name,
        "guestScore",
        b.score,
        "guestMs",
        b.count == questions.size() ? b.ms : limit
      );
    }

    D view(Player me, long now) {
      D v = new D(
        "code",
        code,
        "title",
        title,
        "total",
        questions.size(),
        "start",
        start,
        "now",
        now,
        "end",
        start + limit,
        "ready",
        me.ready,
        "count",
        me.count
      );
      for (Player other : players)
        if (other != me) v.add(
          "opponent",
          other.name,
          "otherCount",
          other.count,
          "otherReady",
          other.ready,
          "online",
          other.socket != null
        );
      if (
        start > 0 && now >= start && now < start + limit && me.count < questions.size()
      ) v.add(
        "question",
        questions.get(me.count).pick("type title options image")
      );
      if (me.count == questions.size()) v.add("mistakes", me.mistakes);
      return v;
    }

    boolean released;
  }

  static void send(WebSocketSession s, D body) {
    if (s == null || !s.isOpen()) return;
    try {
      // Queue socket writes so a slow browser cannot block the room timer.
      var nativeSession = (
        (org.springframework.web.socket.adapter.standard.StandardWebSocketSession) s
      ).getNativeSession(jakarta.websocket.Session.class);
      var remote = nativeSession.getAsyncRemote();
      remote.setSendTimeout(5000);
      remote.sendText(encode(body), result -> {
        if (!result.isOK()) try {
          s.close();
        } catch (java.io.IOException ignored) {}
      });
    } catch (Exception e) {
      try {
        s.close();
      } catch (Exception ignored) {}
    }
  }

  void publish(Room r, long now) {
    boolean finished = r.finished(now);
    for (Player x : r.players) {
      if (!x.recorded && (x.count == r.questions.size() || finished)) {
        duels.study.savePkMistakes(x.uid, x.mistakes);
        x.recorded = true;
      }
    }
    if (finished) {
      D d = duels.db.save("duel", r.result());
      rooms.remove(r.code);
      for (Player x : r.players) send(x.socket, duels.summary(d, x.uid)
        .add("mistakes", x.mistakes, "answered", x.count));
    } else {
      if (r.start > 0 && now >= r.start) r.released = true;
      for (Player x : r.players) send(x.socket, r.view(x, now));
    }
  }

  Room active(String uid) {
    return rooms
      .values()
      .stream()
      .filter(r -> r.find(uid) != null)
      .findFirst()
      .orElse(null);
  }

  // Older pages hide the next question after exactly ten answers.
  static void requireCompatiblePage(D request, int total) {
    check(total == 10 || request.yes("dynamicTotal"),
      "PK 页面已更新，请刷新整个网页后重新进入好友 PK");
  }

  @Override
  protected void handleTextMessage(WebSocketSession s, TextMessage message) {
    try {
      D p = parse(message.getPayload());
      String action = p.req("action");
      if (action.equals("ping")) {
        send(s, new D("pong", true));
        return;
      }
      D u = api.user(p.req("token"));
      check(!u.yes("admin"), "仅学生可参加");
      String uid = u.req("id");
      s.getAttributes().putIfAbsent("owner", uid);
      check(uid.equals(s.getAttributes().get("owner")), "请重新连接");
      check(duels.study.lockedQuestions(uid).isEmpty(), "考试期间不可参加 PK");
      List<D> pool = null;
      String title = "";
      if (action.equals("create")) {
        duels.study.requireSubject(u,p.req("subject"));
        title = duels.db.get("category", p.req("subject")).req("name");
        pool = Duels.draw(duels.study.pool(p.pick("subject")), p, false);
        requireCompatiblePage(p, pool.size());
      }
      synchronized (this) {
        long now = System.currentTimeMillis();
        Room r = active(uid);
        if (r == null) {
          if (action.equals("resume")) {
            send(s, new D("idle", true));
            return;
          }
          if (action.equals("create")) {
            check(rooms.size() < 25, "房间已满，请稍后再试");
            String code;
            do {
              code = id().substring(0, 8);
            } while (rooms.containsKey(code));
            r = new Room(code, title, pool, now);
            rooms.put(code, r);
          } else {
            check(action.equals("join"), "比赛已结束");
            r = rooms.get(p.req("code").toLowerCase(Locale.ROOT));
            check(r != null && r.players.size() == 1, "房间不存在或已满");
            requireCompatiblePage(p, r.questions.size());
          }
          duels.study.requireSubject(u,r.questions.getFirst().s("subject"));
          r.players.add(new Player(u, s));
        }
        duels.study.requireSubject(u,r.questions.getFirst().s("subject"));
        Player me = r.find(uid);
        if (action.equals("resume")) {
          requireCompatiblePage(p, r.questions.size());
          if (me.socket != null && me.socket != s) send(
            me.socket,
            new D("replaced", true)
          );
          me.socket = s;
        }
        check(me.socket == s, "请回到原窗口或重新连接");
        if (r.finished(now)) {
          publish(r, now);
          return;
        }
        if (action.equals("leave")) {
          check(r.start == 0, "比赛已开始");
          cancel(r, "房间已解散");
          return;
        }
        if (action.equals("ready")) {
          check(r.start == 0, "比赛已开始");
          me.ready = true;
          if (
            r.players.size() == 2 &&
            r.players.stream().allMatch(x -> x.ready && x.socket != null)
          ) r.start = now + 3000;
        }
        if (action.equals("answer")) {
          check(r.code.equals(p.s("code")) && r.start > 0, "比赛尚未开始");
          me.answer(p, r.questions, now - r.start);
        }
        publish(r, now);
      }
    } catch (ResponseStatusException e) {
      send(s, new D("error", e.getReason()));
    } catch (IllegalArgumentException e) {
      send(s, new D("error", "输入格式不正确"));
    }
  }

  void cancel(Room r, String reason) {
    rooms.remove(r.code);
    for (Player x : r.players)
      send(x.socket, new D("idle", true, "reason", reason));
  }

  @Override
  public synchronized void afterConnectionClosed(
    WebSocketSession s,
    CloseStatus status
  ) {
    for (Room r : List.copyOf(rooms.values()))
      for (Player x : r.players)
        if (x.socket == s) {
          x.socket = null;
          if (r.start == 0) x.ready = false;
          publish(r, System.currentTimeMillis());
        }
  }

  @Scheduled(fixedDelay = 250)
  synchronized void tick() {
    long now = System.currentTimeMillis();
    for (Room r : List.copyOf(rooms.values())) {
      if (r.start == 0) {
        if (now - r.created >= 300000) cancel(r, "等待超过 5 分钟，房间已关闭");
      } else if (r.finished(now) || (!r.released && now >= r.start)) publish(
        r,
        now
      );
    }
  }
}
