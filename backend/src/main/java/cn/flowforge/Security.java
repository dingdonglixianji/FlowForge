package cn.flowforge;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.*;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;
import java.io.IOException;
import java.util.*;

@Configuration
@RestController
class Security {
    @GetMapping("/api/v1/csrf")
    Map<String,String> csrf(CsrfToken token){ return Map.of("token",token.getToken()); }

    @Bean SecurityFilterChain filters(HttpSecurity http,ObjectMapper json) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
            .requestMatchers("/api/v1/health","/api/v1/csrf","/api/v1/auth/register","/api/v1/auth/login",
                "/v3/api-docs/**","/swagger-ui/**","/error").permitAll()
            .anyRequest().authenticated())
            .requestCache(c->c.disable()).logout(c->c.disable())
            .exceptionHandling(c->c
                .authenticationEntryPoint((req,res,e)->error(json,res,401,"请先登录"))
                .accessDeniedHandler((req,res,e)->error(json,res,403,"请求凭证无效，请刷新重试")))
            .build();
    }

    void error(ObjectMapper json,HttpServletResponse response,int status,String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        json.writeValue(response.getOutputStream(),Map.of("code","HTTP_"+status,"message",message,"traceId",UUID.randomUUID()));
    }
}
