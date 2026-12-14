package passup;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

public class D extends LinkedHashMap<String, Object> {

  static final ObjectMapper JSON = new ObjectMapper();

  public D() {}

  D(Object... pairs) {
    add(pairs);
  }

  D add(Object... pairs) {
    for (int i = 0; i < pairs.length; i += 2) put(
      (String) pairs[i],
      pairs[i + 1]
    );
    return this;
  }

  String s(String k) {
    return Objects.toString(get(k), "").trim();
  }

  String req(String k) {
    check(!s(k).isBlank(), "请填写 " + k);
    return s(k);
  }

  int i(String k) {
    return s(k).isEmpty() ? 0 : Integer.parseInt(s(k));
  }

  long time(String k) {
    return Long.parseLong(req(k));
  }

  boolean yes(String k) {
    return Boolean.TRUE.equals(get(k));
  }

  List<String> list(String k) {
    return ((List<?>) getOrDefault(k, List.of()))
      .stream()
      .map(Object::toString)
      .toList();
  }

  List<D> rows(String k) {
    return ((List<?>) getOrDefault(k, List.of()))
      .stream()
      .map(o -> JSON.convertValue(o, D.class))
      .toList();
  }

  D pick(String fields) {
    var d = new D();
    for (String k : fields.split(" ")) if (containsKey(k)) d.put(k, get(k));
    return d;
  }

  static void check(boolean ok, String message) {
    if (!ok) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, message);
  }

  static String id() {
    return UUID.randomUUID().toString();
  }

  static String encode(Object value) {
    try {
      return JSON.writeValueAsString(value);
    } catch (Exception e) {
      throw new IllegalArgumentException(e);
    }
  }

  static D parse(String value) {
    try {
      return JSON.readValue(value, D.class);
    } catch (Exception e) {
      throw new IllegalArgumentException(e);
    }
  }
}
