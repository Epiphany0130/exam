package passup;

import java.util.*;
import java.util.regex.Pattern;
import static passup.D.check;

/** Printed exam reviews. Fall back to normal page OCR for other layouts. */
final class ExamPdf {
  private static final Pattern START = Pattern.compile(
    "(?m)^(\\d+)\\.\\h*\\((单选|多选|判断)题[,，]\\h*[\\d.]+\\h*分\\)");
  private static final Pattern KEY = Pattern.compile("正确答案[:：]\\h*([A-Z]+|对|错|正确|错误)");
  private static final Pattern FOOTER = Pattern.compile(
    "(?ms)^一\\.\\h*单选题（[\\d.]+\\h*分）.*?考试详情[^\\n]*\\n.*?查看详情\\Rhttps://mooc1\\.chaoxing\\.com/[^\\n]*");
  private static final Pattern COUNT = Pattern.compile("题量[:：]\\h*(\\d+)");

  private static final Pattern NUMBER = Pattern.compile("(?m)^\\h*(\\d{1,3})[.．、](?!\\d)");
  private static final Pattern SECTION = Pattern.compile("(?m)^\\h*[一二三四五六七八九十]+[、.．]\\h*([^\\r\\n]{1,12}题)");

  // Only constrain ordinary worksheets when the text layer gives a coherent sequence.
  static List<D> worksheet(List<D> pages) {
    int last = 0;
    String section = "";
    List<D> result = new ArrayList<>();
    for (D page : pages) {
      var text = page.s("original");
      var start = NUMBER.matcher(text);
      var headings = SECTION.matcher(text);
      boolean heading = headings.find();
      List<String> numbers = new ArrayList<>();
      while (start.find()) {
        boolean reset = false;
        while (heading && headings.start() < start.start()) {
          section = headings.group(1);
          reset = true;
          heading = headings.find();
        }
        int n = Integer.parseInt(start.group(1));
        if (n != last + 1 && !(reset && n == 1)) return pages;
        if (numbers.isEmpty() && !reset && !result.isEmpty() && start.start() > 0) {
          var prev = result.getLast();
          var pics = new ArrayList<>(prev.list("pictures"));
          pics.addAll(page.list("pictures"));
          prev.add("pictures", pics, "continuation", true);
        }
        numbers.add(section + n);
        last = n;
      }
      if (numbers.isEmpty()) return pages;
      result.add(new D().add("original", text, "source", page.s("source"),
        "pictures", page.list("pictures"), "numbers", numbers));
    }
    return result;
  }

  static List<D> group(List<D> pages) {
    if (pages.isEmpty()) return pages;
    var count = COUNT.matcher(pages.getFirst().s("original"));
    if (!count.find()) {
      var groups = worksheet(pages);
      if (groups != pages) return groups;
      var contextual = new ArrayList<D>();
      for (int i = 0; i < pages.size(); i++) {
        D current = pages.get(i);
        var pictures = new ArrayList<>(current.list("pictures"));
        String text = "【当前页】\n" + current.s("original");
        if (i + 1 < pages.size()) {
          D next = pages.get(i + 1);
          pictures.addAll(next.list("pictures"));
          text += "\n【下一页，仅供补全当前页末尾题目】\n" + next.s("original");
        }
        contextual.add(new D("source", current.s("source"), "original", text,
          "pictures", pictures, "pageContext", true));
      }
      return contextual;
    }
    var text = new StringBuilder();
    int[] offsets = new int[pages.size()];
    for (int i = 0; i < pages.size(); i++) {
      offsets[i] = text.length();
      text.append(FOOTER.matcher(pages.get(i).s("original")).replaceAll(""))
        .append('\n');
    }
    var start = START.matcher(text);
    var keys = KEY.matcher(text);
    List<D> batches = new ArrayList<>();
    int number = 0, page = 0, previous = 0;
    while (start.find()) {
      if (start.start() < previous || !start.group(1).equals(String.valueOf(++number))
          || !keys.find(start.end())) return pages;
      previous = keys.end();
      while (page + 1 < offsets.length && offsets[page + 1] <= start.start()) page++;
      int last = page;
      while (last + 1 < offsets.length && offsets[last + 1] < keys.end()) last++;
      String item = text.substring(start.start(), keys.start())
        .replaceAll("我的答案[:：][^\\n]*", "").replace("AI讲解", "").strip();
      String answer = switch (keys.group(1)) {
        case "对", "正确" -> "A";
        case "错", "错误" -> "B";
        default -> keys.group(1);
      };
      if (batches.isEmpty() || batches.getLast().i("page") != page
          || batches.getLast().list("answers").size() >= 8) {
        batches.add(new D("page", page, "first", number, "answers", new ArrayList<String>(),
          "original", "", "pictures", pages.get(page).list("pictures")));
      }
      var batch = batches.getLast();
      var answers = new ArrayList<>(batch.list("answers"));
      answers.add(answer);
      if (last > page) {
        var images = new ArrayList<>(batch.list("pictures"));
        for (int i = page + 1; i <= last; i++) images.addAll(pages.get(i).list("pictures"));
        batch.put("pictures", images);
      }
      batch.add("answers", answers, "source", "第 " + (page + 1) + " 页 · 题 " + batch.i("first") + "–" + number,
        "original", batch.s("original") + "\n" + item + "\n正确答案:" + keys.group(1));
    }
    return number > 0 && count.group(1).equals(String.valueOf(number)) ? batches : pages;
  }

  static void verify(D batch, List<D> rows) {
    var answers = batch.list("answers");
    var numbers = batch.list("numbers");
    if (!numbers.isEmpty()) {
      check(rows.size() == numbers.size(), "预计 " + numbers.size() + " 题，识别到 " + rows.size() + " 题，请重试本批");
      for (int i = 0; i < rows.size(); i++) {
        String expected = numbers.get(i).replaceFirst("^.*题", "");
        check(expected.equals(rows.get(i).s("number")), "题号不符，预期第 " + expected + " 题，请重试本批");
      }
    }
    if (answers.isEmpty()) return;
    check(rows.size() == answers.size(), "识别题数不符，请重试本批");
    for (int i = 0; i < rows.size(); i++) {
      D q = rows.get(i);
      check(q.i("number") == batch.i("first") + i, "题号不符，请重试本批");
      q.req("title");
      q.put("answer", answers.get(i));
      if ("判断".equals(q.s("type"))) q.put("options", List.of("正确", "错误"));
    }
  }
}
