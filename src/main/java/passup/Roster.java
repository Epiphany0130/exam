package passup;

import static passup.D.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

@RestController
class Roster {

  @Autowired
  Api api;

  static boolean valid(String no) {
    return !no.equalsIgnoreCase("admin") && no.matches("[a-zA-Z0-9_-]{1,64}");
  }

  // Existing class labels may include a space before the year and class number.
  private static List<String> classKey(String parent, String name) {
    return List.of(parent, name.replaceAll("[\\s\\p{Zs}]+(?=[0-9]{4}$)", ""));
  }

  static boolean restorable(D user) {
    return user.yes("deleted") && !user.yes("admin");
  }

  static D student(D row, D existing) {
    if (existing != null) {
      check(restorable(existing), "学号已存在");
      if (!row.s("name").isEmpty()) existing.put("name", row.s("name"));
      return existing.add("deleted", false, "disabled", false, "epoch", id());
    }
    return new D("studentId", row.req("studentId"), "name", row.s("name"),
      "pending", true, "epoch", id(), "balance", 0);
  }

  static D apply(Records db, List<D> rows, boolean confirm) {
    check(!rows.isEmpty(), "名单为空");
    var existing = new TreeMap<String, D>(String.CASE_INSENSITIVE_ORDER);
    for (D u : db.all("user")) existing.put(Api.number(u), u);
    var seen = new TreeSet<String>(String.CASE_INSENSITIVE_ORDER);
    var result = new ArrayList<D>();
    var majors = new HashMap<String, String>();
    var classes = new HashMap<List<String>, String>();
    if (confirm) for (var g : db.all("group")) {
      if (g.s("type").equals("major"))
        majors.putIfAbsent(g.s("name"), g.req("id"));
      if (g.s("type").equals("class"))
        classes.putIfAbsent(classKey(g.s("parent"), g.s("name")), g.req("id"));
    }
    if (majors.containsKey("计算机科学与技术"))
      majors.putIfAbsent("计算机科学", majors.get("计算机科学与技术"));
    for (var row : rows) {
      String no = row.s("studentId");
      D previous = existing.get(no);
      String status = !valid(no)
        ? "学号无效"
        : !seen.add(no)
          ? "名单重复"
          : previous != null
            ? (restorable(previous) ? "待恢复" : "已存在")
            : "待导入";
      if (confirm && (status.equals("待导入") || status.equals("待恢复"))) {
        var u = student(row, previous);
        String majorName = row.s("majorName");
        String className = row.s("className");
        if (!majorName.isBlank()) {
          String parent = majors.computeIfAbsent(majorName, name ->
            db.save("group", new D("type", "major", "name", name)).req("id")
          );
          if (!parent.equals(u.s("major"))) u.remove("group");
          u.put("major", parent);
          if (!className.isBlank()) {
            String group = classes.computeIfAbsent(classKey(parent, className), key ->
              db.save("group", new D("type", "class", "parent", parent, "name", className)).req("id")
            );
            u.put("group", group);
          }
        }
        db.save("user", u);
        status = previous == null ? "已导入" : "已恢复";
      }
      result.add(
        row.pick("studentId name majorName className").add("result", status)
      );
    }
    return Api.items(result);
  }

  @PostMapping("/api/roster/preview")
  D preview(
    @RequestHeader("X-Session") String token,
    @RequestParam MultipartFile file
  ) {
    check(api.user(token).yes("admin"), "需要管理员权限");
    try {
      return api.run(token, "previewRoster", new D("rows", read(file)));
    } catch (ResponseStatusException e) {
      throw e;
    } catch (Exception e) {
      throw new IllegalArgumentException("无法读取名单");
    }
  }

  static List<D> read(MultipartFile file) throws Exception {
    String name = Objects.toString(file.getOriginalFilename(), "").toLowerCase(
      Locale.ROOT
    );
    List<List<String>> lines = new ArrayList<>();
    try (var in = file.getInputStream()) {
      if (name.endsWith(".csv")) {
        var reader = new BufferedReader(
          new InputStreamReader(in, StandardCharsets.UTF_8)
        );
        for (String line; (line = reader.readLine()) != null; ) {
          if (line.isBlank()) continue;
          lines.add(
            Arrays.stream(line.replace("\uFEFF", "").split("[,，\t]", -1))
              .map(x -> x.trim().replaceAll("^\"|\"$", ""))
              .toList()
          );
        }
      } else {
        check(
          name.endsWith(".xlsx") || name.endsWith(".xls"),
          "请上传 Excel 或 CSV"
        );
        try (var book = WorkbookFactory.create(in)) {
          var fmt = new DataFormatter();
          for (Row row : book.getSheetAt(0)) {
            List<String> cols = new ArrayList<>();
            for (int i = 0; i < row.getLastCellNum(); i++) {
              Cell cell = row.getCell(i);
              String value = fmt.formatCellValue(cell).trim();
              if (
                cell != null &&
                cell.getCellType() == CellType.NUMERIC &&
                cell.getCellStyle().getDataFormat() == 0
              ) value = java.math.BigDecimal.valueOf(cell.getNumericCellValue())
                .stripTrailingZeros()
                .toPlainString();
              cols.add(value);
            }
            if (cols.stream().anyMatch(x -> !x.isEmpty())) lines.add(cols);
          }
        }
      }
    }
    check(
      !lines.isEmpty() && lines.getFirst().contains("学号"),
      "首行需要包含学号列"
    );
    var header = lines.removeFirst();
    var result = new ArrayList<D>();
    for (var cols : lines) {
      D row = new D();
      for (int i = 0; i < Math.min(cols.size(), header.size()); i++) {
        String field = switch (header.get(i)) {
          case "学号" -> "studentId";
          case "姓名", "真实姓名" -> "name";
          case "专业" -> "majorName";
          case "班级" -> "className";
          default -> "";
        };
        if (!field.isEmpty()) row.put(field, cols.get(i));
      }
      result.add(row);
    }
    return result;
  }
}
