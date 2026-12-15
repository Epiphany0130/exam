package passup;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class RacesTest {

  @Test
  void serverClockAndPrivateScoring() {
    var qs = Collections.nCopies(
      10,
      new D(
        "title",
        "选择",
        "type",
        "单选",
        "options",
        List.of("甲", "乙"),
        "answer",
        "A",
        "explanation",
        "甲"
      )
    );
    var room = new Races.Room("12345678", "竞速", qs, 1000);
    var a = new Races.Player(new D("id", "a"), null);
    var b = new Races.Player(new D("id", "b"), null);
    room.players.addAll(List.of(a, b));
    room.start = 4000;
    assertFalse(room.view(a, 3999).containsKey("question"));
    var first = new D("answer", "A", "index", 0);
    assertThrows(ResponseStatusException.class, () -> a.answer(first, qs, -1));
    a.answer(first, qs, 1);
    assertThrows(ResponseStatusException.class, () -> a.answer(first, qs, 2));
    assertEquals(1, room.view(b, 4001).i("otherCount"));
    assertFalse(D.encode(room.view(b, 4001)).contains("answer"));
    assertFalse(room.view(b, 4001).containsKey("otherScore"));
    assertFalse(room.finished(183999));
    assertTrue(room.finished(184000));
    assertThrows(ResponseStatusException.class, () ->
      b.answer(first, qs, 180000)
    );
    assertEquals(1, room.result().i("hostScore"));
    assertEquals(180000, room.result().time("guestMs"));
  }
}
