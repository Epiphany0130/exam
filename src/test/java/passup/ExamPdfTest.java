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

  @Test void keepsUnrecognizedPagesIntact() {
    var pages = List.of(page("题量：2\n1. (单选题, 1 分)题干\n正确答案:A"));
    assertSame(pages, ExamPdf.group(pages));
  }
}
