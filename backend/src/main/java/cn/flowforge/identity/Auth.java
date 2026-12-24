package cn.flowforge.identity;

import java.util.*;
import jakarta.servlet.http.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import cn.flowforge.identity.Access.Session;

@RestController
@RequestMapping("/api/v1")
class Auth {
    final Access access;
    final Accounts accounts;
    final HttpServletRequest req;
    Auth(Access access,Accounts accounts,HttpServletRequest req){
        this.access=access; this.accounts=accounts; this.req=req;
    }

    record Registration(@NotBlank @Size(max=80) String company,@Email @NotBlank @Size(max=180) String email,
                        @NotBlank @Size(min=8,max=72) String password){}
    record Login(@Email @NotBlank String email,@NotBlank @Size(max=72) String password){}
    record Switch(@Positive long tenantId){}

    @PostMapping("/auth/register")
    Object register(@Valid @RequestBody Registration r){
        return establish(accounts.register(r.company,r.email,r.password),null);
    }
    @PostMapping("/auth/login")
    Object login(@Valid @RequestBody Login r){
        return establish(accounts.login(r.email,r.password),null);
    }
    @PostMapping("/auth/logout")
    void logout(){req.getSession().invalidate();SecurityContextHolder.clearContext();}

    @PostMapping("/me/active-tenant")
    Object change(@AuthenticationPrincipal Session current,@Valid @RequestBody Switch target){
        if(!current.context().equals(req.getHeader("X-Context"))) throw new ResponseStatusException(CONFLICT,"请刷新页面");
        return establish(current.user(),target.tenantId);
    }

    private Object establish(long uid,Long target){
        var choices=accounts.tenants(uid);
        if(choices.isEmpty())throw new ResponseStatusException(FORBIDDEN,"没有可用企业");
        long t=target==null?Long.parseLong(choices.getFirst().get("id").toString()):target;
        var principal=new Session(uid,t,UUID.randomUUID().toString());
        var result=me(principal);
        var context=SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal,null,List.of()));
        if(target==null)req.getSession().invalidate();
        req.getSession().setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,context);
        return result;
    }

    @GetMapping("/me")
    Object me(@AuthenticationPrincipal Session current){
        var scope=access.require(current,null);
        return Map.of("tenantId",String.valueOf(scope.tenant()),"context",current.context(),
          "tenants",accounts.tenants(current.user()),"permissions",scope.permissions(),
          "email",access.db.queryForObject("select email from users where id=?",String.class,current.user()),
          "roles",access.db.queryForList("""
              select r.name from roles r join member_roles m on r.tenant_id=m.tenant_id and m.role_id=r.id
              where r.tenant_id=? and m.member_id=?
              """,String.class,scope.tenant(),scope.member()));
    }
}
