package passup;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.junit.jupiter.api.*;
import static org.junit.jupiter.api.Assertions.*;
import static passup.D.*;
@SpringBootTest(properties={"spring.datasource.url=jdbc:h2:mem:pass;MODE=MySQL","admin.password=demoPass123"})
@org.springframework.test.context.TestExecutionListeners(org.springframework.test.context.support.DependencyInjectionTestExecutionListener.class)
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
 String subject(){return call(admin,"category","type","subject","name",id()).s("id");}
 D question(String sub,String type){return call(admin,"question","subject",sub,"title",id(),"type",type,"level","简单","options",java.util.List.of("甲","乙","丙"),"answer",type.equals("多选")?"AC":"A");}
 @Test void P02_P04_P05(){
 String sub=subject();var q=question(sub,"多选");
 for(int i=0;i<4;i++){
 var r=call(student,"practice","subject",sub,"mode","顺序","restart",true);
 assertFalse(r.rows("questions").getFirst().containsKey("answer"));
 for(int k=0;k<2;k++)call(student,"answer","id",r.s("id"),"index",0,"value",i==0?"A":"CA");
 assertEquals(i<3?1:0,call(student,"bank").list("wrong").size());
 }
 assertEquals(4,db.all("event").stream().filter(x->x.s("question").equals(q.s("id"))).count());
 }
}
