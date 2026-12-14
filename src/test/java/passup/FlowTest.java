package passup;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static passup.D.*;
@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:pass;MODE=MySQL","admin.password=demoPass123"})
class FlowTest {
 @Autowired Api api;
 @Autowired Records db;
 D admin,student;
 D call(D user,String action,Object... pairs){return api.run(user.s("token"),action,new D(pairs));}
 @BeforeEach void setup(){
 admin=call(new D(),"login","username","admin","password","demoPass123");
 String major=call(admin,"group","name",id(),"type","major").s("id");
 String group=call(admin,"group","name",id(),"type","class","parent",major).s("id");
 String code=call(admin,"invite","count",1,"uses",1,"expires",System.currentTimeMillis()+60000).rows("items").getFirst().s("id");
 D form=new D("username",id(),"name","小林","password","demoPass123","group",group,"major",major,"code",code,"email","a@b.cn");
 student=api.run("","register",form);
 assertThrows(Exception.class,()->api.run("","register",form.add("username",id())));
 }
 @Test void P01(){
 assertEquals(30,call(student,"me").i("balance"));
 assertThrows(Exception.class,()->call(student,"invite"));
 var u=call(student,"me");
 assertThrows(Exception.class,()->call(student,"recover","username",u.s("username"),"email","a@b.cn","password","newPassword"));
 call(student,"recover","username",u.s("username"),"email","a@b.cn","password","newPassword","recovery",student.s("recovery"));
 assertThrows(Exception.class,()->call(student,"me"));
 }
}
