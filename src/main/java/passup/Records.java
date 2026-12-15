package passup;

import static passup.D.*;

import java.util.*;
import org.apache.ibatis.annotations.*;

@Mapper
interface Records {
  @Select("select id from serial_lock where id=1 for update")
  int lock();

  @Select("select payload from records where kind=#{kind} and id=#{id}")
  String raw(String kind, String id);

  @Select("select payload from records where kind=#{kind} order by id")
  List<String> scan(String kind);

  @Select("""
    <script>
    select payload from records where kind='question' and id in
    <foreach collection="ids" item="id" open="(" separator="," close=")">
      #{id}
    </foreach>
    </script>
    """)
  List<String> questions(@Param("ids") List<String> ids);

  @Insert(
    "insert into records(kind,id,payload) values(#{kind},#{id},#{payload}) on duplicate key update payload=#{payload}"
  )
  void write(String kind, String id, String payload);

  @Delete("delete from records where kind=#{kind} and id=#{id}")
  void delete(String kind, String id);

  default D find(String kind, String key) {
    String v = raw(kind, key);
    return v == null ? null : parse(v);
  }

  default D get(String kind, String key) {
    var d = find(kind, key);
    check(d != null, "记录不存在");
    return d;
  }

  default List<D> all(String kind) {
    return scan(kind).stream().map(D::parse).toList();
  }

  default D save(String kind, D d) {
    if (d.s("id").isEmpty()) d.put("id", id());
    write(kind, d.s("id"), encode(d));
    return d;
  }
}
