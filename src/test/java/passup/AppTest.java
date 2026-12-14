package passup;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class AppTest {

  @Test
  void health() {
    assertEquals("PassUp", new App().health());
  }
}
