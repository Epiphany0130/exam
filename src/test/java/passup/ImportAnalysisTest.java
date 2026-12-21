package passup;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class ImportAnalysisTest {
  @Test void acceptsWrappedAndBareMathResponses() {
    String array = "[{\"title\":\"$\\\\ln x$\"},{\"title\":\"y\"}]";
    var rows = Imports.modelItems("```json\n" + array + "\n```");
    assertEquals(2, rows.size());
    assertEquals("$\\ln x$", rows.getFirst().s("title"));
    assertEquals(rows, Imports.modelItems("{\"items\":" + array + "}"));
    assertThrows(org.springframework.web.server.ResponseStatusException.class,
      () -> Imports.modelItems(array.substring(0, array.length() - 1)));
  }

  @Test void mathCommandsSurviveJsonEscapes() {
    String math = "$\\frac{\\tan x}{\\sqrt{x}}$";
    for (String value : List.of(math, math.replace("\\", "§"), math.replace("\\", "\\\\"))) {
      var rows = Imports.modelItems("[{\"title\":\"" + value + "\"}]");
      assertEquals(math, rows.getFirst().s("title"));
    }
  }

  @Test void formulaDelimitersAreNotRequiredForBlankAnswers() {
    assertTrue(Study.matchesBlank("$-2$", "-2"));
    assertTrue(Study.matchesBlank("$$\\frac{1}{2}$$", "\\frac{1}{2}"));
    assertFalse(Study.matchesBlank("$-2$", "2"));
  }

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
    var c = new D("type", "判断", "options", List.of("正确", "错误"));
    var d = new D("type", "填空", "answer", "12");
    Imports.applyAnalysis(List.of(a,b,c,d), List.of(
      result(1,"AC"), result(3,"21"), result(0,"A"), result(2,"B")));
    assertEquals("B", a.s("answer"));
    assertTrue(a.yes("answerMismatch"));
    assertEquals("知识点0", a.s("explanation"));
    assertFalse(a.containsKey("solution"));
    assertFalse(b.yes("answerMismatch"));
    assertEquals("C、A", b.s("answer"));
    assertEquals("B", c.s("answer"));
    assertTrue(c.yes("generatedAnswer"));
    assertFalse(a.yes("generatedAnswer"));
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
