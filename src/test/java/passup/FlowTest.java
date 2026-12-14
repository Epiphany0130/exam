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
 @Test void P06_P07_P08(){
 String sub=subject();question(sub,"单选");question(sub,"简答");
 var counts=new D("单选",1,"简答",1);
 var a=call(student,"mock","subject",sub,"minutes",20,"counts",counts);
 assertFalse(a.rows("questions").getFirst().containsKey("answer"));
 var id=a.s("id");
 call(student,"save","id",id,"values",java.util.List.of("A","内容"));
 assertEquals("待自评",call(student,"submit","id",id).s("state"));
 assertEquals(2,call(student,"score","id",id,"scores",java.util.List.of(0,1),"publish",true).i("total"));
 assertEquals(2,call(student,"submit","id",id).i("total"));
 }
 @Test void publishedExam(){
 String sub=subject();D q=question(sub,"简答");long now=System.currentTimeMillis();
 var paper=call(admin,"paper","title","期末","published",true,"subject",sub,"open",now-1,"close",now+60000,"limit",1,"minutes",20,"questions",java.util.List.of(q.add("points",3)));
 String key=call(student,"start","id",paper.s("id")).s("id");
 assertEquals(key,call(student,"start","id",paper.s("id")).s("id"));
 call(student,"submit","id",key,"values",java.util.List.of("test"));
 assertThrows(Exception.class,()->call(student,"score","id",key,"scores",java.util.List.of(3)));
 assertThrows(Exception.class,()->call(admin,"score","id",key,"scores",java.util.List.of(4)));
 assertEquals(2,call(admin,"score","id",key,"scores",java.util.List.of(2),"publish",true).i("total"));
 assertThrows(Exception.class,()->call(student,"start","id",paper.s("id")));
 }
 @Autowired Tutor tutor;
 @Test void P11(){
 String username=call(student,"me").s("username");String ref=id();
 for(int i=0;i<2;i++)call(admin,"credit","rows",java.util.List.of(new D("username",username,"ref",ref,"amount",250)));
 assertEquals(280,call(student,"me").i("balance"));
 var q=question(subject(),"单选");
 var request=new D("ref",id(),"id",q.s("id"),"text","讲一下");
 D r=tutor.reserve(student.s("token"),request);
 assertEquals(279,call(student,"me").i("balance"));
 tutor.finish(r,"",false,new D());tutor.finish(r,"",false,new D());
 assertEquals(280,call(student,"me").i("balance"));
 assertThrows(Exception.class,()->tutor.reserve(student.s("token"),request));
 assertEquals(2000,Tutor.limit(6000,50,1,2));
 assertThrows(Exception.class,()->Tutor.limit(10001,50,1,2));
 }
 @Autowired Imports imports;
 @Test void P03(){
 String sub=subject();D q=question(sub,"单选");
 D copy=q.pick("subject title type options answer level").add("ref",id(),"options",java.util.List.of("乙","甲","丙"));
 var body=new D("rows",java.util.List.of(copy));
 assertEquals("重复",imports.confirm(admin.s("token"),body).rows("items").getFirst().s("result"));
 copy.put("keep",true);
 imports.confirm(admin.s("token"),body);imports.confirm(admin.s("token"),body);
 assertEquals(2,db.all("question").stream().filter(x->x.s("subject").equals(sub)).count());
 }
 @Test void P09_P12(){
 String sub=subject();var q=question(sub,"单选");
 String id=call(student,"practice","mode","顺序","subject",sub).s("id");
 call(student,"answer","id",id,"index",0,"value","B");
 assertEquals(1,call(student,"stats").rows("events").size());
 var f=call(student,"feedback","question",q.s("id"),"text","答案错误");
 call(admin,"resolve","id",f.s("id"),"result","已修正");
 assertEquals("已修正",call(student,"news").rows("feedback").getFirst().s("result"));
 assertThrows(Exception.class,()->call(student,"dashboard"));
 }
}
