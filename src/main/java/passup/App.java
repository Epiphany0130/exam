package passup;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.*;
import org.springframework.scheduling.annotation.EnableScheduling;
@SpringBootApplication
@EnableScheduling
@RestController
public class App {
 public static void main(String[] args){SpringApplication.run(App.class,args);}
 @GetMapping("/api/health") String health(){return "PassUp";}
}
