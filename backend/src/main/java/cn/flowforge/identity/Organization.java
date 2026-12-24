package cn.flowforge.identity;

import java.util.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import cn.flowforge.identity.Access.Session;

@RestController
@RequestMapping("/api/v1")
class Organization {
    private final Access access;
    private final Accounts accounts;
    private final JdbcTemplate db;
    Organization(Access access,Accounts accounts){this.access=access;this.accounts=accounts;this.db=access.db;}

    record Role(@NotBlank @Size(max=32) String name,@NotEmpty List<@NotBlank String> permissions){}
    record Member(@Email @NotBlank String email,@NotEmpty List<@Positive Long> roleIds,@NotNull Boolean active){}

    private long authorize(Session s){
        // Serialize organization writes before reading grants and counting administrators.
        db.queryForObject("select id from tenants where id=? for update",Long.class,s.tenant());
        return access.require(s,"org.manage").tenant();
    }

    @GetMapping({"/roles","/roles/{id}"})
    Object roles(@AuthenticationPrincipal Session s,@PathVariable(required=false) Long id){
        long t=access.require(s,"org.manage").tenant();
        var rows=db.queryForList("""
            select cast(r.id as char) id,r.code,r.name,group_concat(p.permission) permissions
            from roles r join role_permissions p on p.tenant_id=r.tenant_id and p.role_id=r.id
            where r.tenant_id=? and (? is null or r.id=?) group by r.id order by r.id
            """,t,id,id);
        return response(rows,id);
    }

    @PostMapping("/roles")
    @Transactional
    public void createRole(@AuthenticationPrincipal Session s,@Valid @RequestBody Role role){
        accounts.addRole(authorize(s),UUID.randomUUID().toString(),role.name,role.permissions);
    }

    @PutMapping("/roles/{id}")
    @Transactional
    public void updateRole(@AuthenticationPrincipal Session s,@PathVariable long id,@Valid @RequestBody Role role){
        long t=authorize(s);
        if(db.update("update roles set name=? where tenant_id=? and id=? and code!='ADMIN'",role.name.strip(),t,id)==0)
            throw new ResponseStatusException(NOT_FOUND,"角色不存在或受保护");
        db.update("delete from role_permissions where tenant_id=? and role_id=?",t,id);
        accounts.grant(t,id,role.permissions);
    }

    @GetMapping({"/members","/members/{id}"})
    Object members(@AuthenticationPrincipal Session s,@PathVariable(required=false) Long id){
        long t=access.require(s,"org.manage").tenant();
        var rows=db.queryForList("""
            select cast(m.id as char) id,u.email,m.active,group_concat(r.id order by r.id) roleIds,
            group_concat(r.name order by r.id separator '、') roles from memberships m
            join users u on u.id=m.user_id join member_roles a on a.tenant_id=m.tenant_id and a.member_id=m.id
            join roles r on r.tenant_id=m.tenant_id and r.id=a.role_id
            where m.tenant_id=? and (? is null or m.id=?) group by m.id,u.email order by m.id
            """,t,id,id);
        return response(rows,id);
    }

    private Object response(List<Map<String,Object>> rows,Long id){
        if(id==null)return Map.of("items",rows,"total",rows.size());
        if(rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND,"记录不存在");
        return rows.getFirst();
    }

    @PostMapping("/members")
    @Transactional
    public void add(@AuthenticationPrincipal Session s,@Valid @RequestBody Member member){
        long t=authorize(s);
        if(db.update("insert into memberships(tenant_id,user_id,active) select ?,id,? from users where email=? and active",
                t,member.active,member.email)==0)throw new ResponseStatusException(NOT_FOUND,"请先注册该邮箱");
        assign(t,accounts.lastId(),member.roleIds);
    }

    @PutMapping("/members/{id}")
    @Transactional
    public void update(@AuthenticationPrincipal Session s,@PathVariable long id,@Valid @RequestBody Member member){
        long t=authorize(s);
        if(db.update("update memberships set active=? where tenant_id=? and id=?",member.active,t,id)==0)
            throw new ResponseStatusException(NOT_FOUND,"成员不存在");
        db.update("delete from member_roles where tenant_id=? and member_id=?",t,id);
        assign(t,id,member.roleIds);
        if(db.queryForObject("""
            select count(*) from memberships m join users u on u.id=m.user_id
            join member_roles a on a.tenant_id=m.tenant_id and a.member_id=m.id
            join roles r on r.tenant_id=a.tenant_id and r.id=a.role_id
            where m.tenant_id=? and r.code='ADMIN' and m.active and u.active
            """,Integer.class,t)==0)throw new ResponseStatusException(CONFLICT,"至少保留一名有效企业管理员");
    }

    private void assign(long t,long member,List<Long> ids){
        for(long id:ids){
            if(db.update("insert into member_roles select tenant_id,?,id from roles where tenant_id=? and id=?",member,t,id)==0)
                throw new ResponseStatusException(NOT_FOUND,"角色不存在");
        }
    }
}
