package passup;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImportAnalysisTest {
  @Test void keepsGoodLinesAndOnlyFillsMissingIds() {
    String[] results = new String[3];
    Imports.readExplanations("Q102|包含\"不可靠\"和竖线|不影响解析\nQ103|错行\nQ103|重复\nQ999|无效", results);
    assertArrayEquals(new String[]{null, "包含\"不可靠\"和竖线|不影响解析", null}, results);
    Imports.readExplanations("Q103：第三题\nQ102|禁止覆盖\nQ101｜第一题", results);
    assertArrayEquals(new String[]{"第一题", "包含\"不可靠\"和竖线|不影响解析", "第三题"}, results);
  }

  D result(int i, String answer) {
    return new D("index", i, "solution", answer, "explanation", "知识点" + i);
  }

  @Test
  void retainsSourceAnswersEvenIfResultsArriveOutOfOrder() {
    var a = new D("type", "单选", "answer", "B");
    var b = new D("type", "多选", "answer", "C、A");
    var c = new D("type", "判断");
    var d = new D("type", "填空", "answer", "12");
    Imports.applyAnalysis(List.of(a,b,c,d), List.of(
      result(1,"AC"), result(3,"21"), result(0,"A"), result(2,"B")));
    assertEquals("B", a.s("answer"));
    assertTrue(a.yes("answerMismatch"));
    assertEquals("知识点0", a.s("explanation"));
    assertFalse(a.containsKey("solution"));
    assertFalse(b.yes("answerMismatch"));
    assertEquals("C、A", b.s("answer"));
    assertFalse(c.containsKey("answer"));
    assertFalse(c.yes("answerMismatch"));
    assertTrue(d.yes("answerMismatch"));
  }

  @Test
  void acceptsJudgmentWords() {
    var q = new D("type", "判断", "answer", "B");
    Imports.applyAnalysis(List.of(q), List.of(result(0, "错误")));
    assertFalse(q.yes("answerMismatch"));
    assertEquals("B", q.s("answer"));
  }

  @Test
  void rejectsDuplicateMappings() {
    assertThrows(org.springframework.web.server.ResponseStatusException.class,
      () -> Imports.applyAnalysis(List.of(new D(),new D()),
        List.of(result(0,"A"),result(0,"B"))));
  }
}
