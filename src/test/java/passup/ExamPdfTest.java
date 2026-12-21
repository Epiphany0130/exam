package passup;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class ExamPdfTest {
  D page(String text) {
    return new D("original", text, "pictures", List.of("image"));
  }

  @Test void joinsPagesAndChecksModelOrder() {
    var pages = List.of(page("题量： 2\n1. (单选题, 1 分)问题\nA.甲\n一. 单选题（1 分）\n1 2 3\n考试详情 返回\n时间 查看详情\nhttps://mooc1.chaoxing.com/example"),
      page("B.乙\n我的答案:A 正确答案:B\n2. (判断题, 0.5 分)命题\n我的答案:对 正确答案:错"),
      page("仅页脚"));
    var groups = ExamPdf.group(pages);
    assertEquals(2, groups.size());
    var first = groups.getFirst();
    assertEquals(2, first.list("pictures").size());
    assertTrue(first.s("original").contains("B.乙"));
    assertFalse(first.s("original").contains("我的答案"));
    assertFalse(first.s("original").contains("https"));
    assertEquals(List.of("B"), groups.getLast().list("answers"));
    var q = new D("number", 1, "answer", "A", "title", "问题");
    ExamPdf.verify(first, List.of(q));
    assertEquals("B", q.s("answer"));
    assertThrows(ResponseStatusException.class, () -> ExamPdf.verify(first, List.of()));
    assertThrows(ResponseStatusException.class, () -> ExamPdf.verify(groups.getLast(), List.of(q)));
  }

  @Test void worksheetsKeepContinuationsWithTheStartingPage() {
    var groups = ExamPdf.group(List.of(page("一、选择题\n1.问题\n2.跨页题"),
      page("A.甲 B.乙\n3.下一题\n二、填空题\n1.填空"), page("2.另一个填空")));
    assertTrue(groups.getFirst().yes("continuation"));
    assertEquals(2, groups.getFirst().list("pictures").size());
    assertEquals(1, groups.get(1).list("pictures").size());
    assertEquals(List.of("选择题3","填空题1"), groups.get(1).list("numbers"));
    ExamPdf.verify(groups.get(1), List.of(new D("number", 3), new D("number", 1)));
    assertThrows(ResponseStatusException.class, () -> ExamPdf.verify(groups.get(1), List.of()));
    assertThrows(ResponseStatusException.class, () ->
      ExamPdf.verify(groups.get(1), List.of(new D("number", 2), new D("number", 1))));
  }

  @Test void keepsUnrecognizedPagesIntact() {
    var pages = List.of(page("题量：2\n1. (单选题, 1 分)题干\n正确答案:A"));
    assertSame(pages, ExamPdf.group(pages));
  }

  @Test void unnumberedOrIrregularWorksheetsIncludeNextPageAsContext() {
    var pages = List.of(page("【选择题】\n3.第一题\n5.跨页题"),
      page("续文及答案\n1.下一题"), page("续文"));
    var groups = ExamPdf.group(pages);
    assertEquals(3, groups.size());
    assertEquals(2, groups.getFirst().list("pictures").size());
    assertTrue(groups.getFirst().s("original").contains("续文及答案"));
    assertTrue(groups.getFirst().yes("pageContext"));
    assertEquals(1, groups.getLast().list("pictures").size());
  }
}
