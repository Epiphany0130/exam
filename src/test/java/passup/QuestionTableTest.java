package passup;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

class QuestionTableTest {
  @Test void templates() throws Exception {
    for (String name : List.of("questions.xlsx", "questions.docx")) {
      var file = new MockMultipartFile("file", name, null, Files.readAllBytes(Path.of("web/public", name)));
      var pages = new Imports().read(file);
      assertEquals(1, pages.size());
      var rows = pages.getFirst().rows("direct");
      assertEquals(List.of("B","AB","A","60","能被2整除的整数。"),
        rows.stream().map(q -> q.s("answer")).toList());
    }
  }

  @Test void mixed() {
    var pages = new ArrayList<D>();
    var data = new ArrayList<List<String>>();
    data.add(QuestionTable.HEADER);
    for (int i=0; i<23; i++)
      data.add(List.of("单选","题"+i,"甲","乙","","",i==11?"C":"A","","",""));
    assertTrue(QuestionTable.read(pages,"test",data));
    assertEquals(22, pages.stream().mapToInt(p -> p.rows("direct").size()).sum());
    assertEquals(1, pages.stream().filter(p -> !p.containsKey("direct")).count());
    assertTrue(pages.get(2).s("original").contains("题11"));
  }
}
