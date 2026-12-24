package cn.flowforge;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;
import java.util.Map;

@SpringBootApplication(exclude=org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration.class)
@RestController
public class App {
    public static void main(String[] args) { SpringApplication.run(App.class,args); }
    private final JdbcTemplate db;
    App(JdbcTemplate db){this.db=db;}

    @GetMapping("/api/v1/health")
    ResponseEntity<?> health(){
        try {
            db.queryForObject("select version from schema_marker where id=1",Integer.class);
            return ResponseEntity.ok(Map.of("api",true,"database",true));
        } catch(org.springframework.dao.DataAccessException ex){
            return ResponseEntity.status(503).body(Map.of("api",true,"database",false));
        }
    }
}
