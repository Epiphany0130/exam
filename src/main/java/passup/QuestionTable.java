package passup;

import java.util.*;

final class QuestionTable {
  static final List<String> HEADER = List.of(
    "题型", "题干", "A", "B", "C", "D", "答案", "难度", "章节", "标签"
  );

  static D question(List<String> cells) {
    if (cells.size() != HEADER.size()) return null;
    String type = cells.get(0), answer = cells.get(6);
    String level = cells.get(7).isBlank() ? "中等" : cells.get(7);
    if (!Study.types.contains(type) || cells.get(1).isBlank() || answer.isBlank()
        || !List.of("简单", "中等", "困难").contains(level)) return null;
    var options = new ArrayList<>(cells.subList(2, 6));
    while (!options.isEmpty() && options.getLast().isBlank()) options.removeLast();
    if (type.equals("单选") || type.equals("多选")) {
      answer = Study.normalized(answer);
      int n = options.size();
      if (n < 2 || options.stream().anyMatch(String::isBlank)
          || answer.isEmpty() || answer.chars().distinct().count() != answer.length()
          || !answer.chars().allMatch(c -> c >= 'A' && c < 'A' + n)
          || type.equals("单选") != (answer.length() == 1)) return null;
    } else {
      if (!options.isEmpty()) return null;
      if (type.equals("判断")) {
        answer = switch (answer) {
          case "正确", "对", "√", "A" -> "A";
          case "错误", "错", "×", "B" -> "B";
          default -> "";
        };
        if (answer.isEmpty()) return null;
        options.addAll(List.of("正确", "错误"));
      }
    }
    return new D("type", type, "title", cells.get(1), "options", options,
      "answer", answer, "level", level, "chapterName", cells.get(8),
      "tagNames", Arrays.stream(cells.get(9).split("[,，、]")).map(String::trim)
        .filter(x -> !x.isBlank()).toList(), "ref", D.id());
  }

  static boolean read(List<D> pages, String name, List<List<String>> data) {
    if (data.isEmpty() || !HEADER.equals(data.getFirst())) return false;
    D batch = null;
    List<D> questions = List.of();
    for (int i = 1; i < data.size(); i++) {
      var cells = data.get(i);
      if (cells.stream().allMatch(String::isBlank)) continue;
      var q = question(cells);
      String line = String.join(" | ", cells);
      String source = name + " · 第 " + (i + 1) + " 行";
      if (q == null) {
        pages.add(new D("source", source + " · 格式不符", "pictures", List.of(),
          "original", String.join(" | ", HEADER) + "\n" + line));
        batch = null;
        continue;
      }
      if (batch == null || questions.size() >= 10 ||
          batch.s("original").length() + line.length() > 8000) {
        questions = new ArrayList<>();
        batch = new D("source", source + " 起 · 模板", "original", "",
          "pictures", List.of(), "direct", questions);
        pages.add(batch);
      }
      questions.add(q.add("location", source));
      batch.add("original", batch.s("original") + "\n" + line);
    }
    return true;
  }
}
