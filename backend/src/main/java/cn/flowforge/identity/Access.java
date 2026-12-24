package cn.flowforge.identity;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import java.util.*;

@Component
public class Access {
    public record Session(long user,long tenant,String context) implements java.io.Serializable {}
    public record Scope(long tenant,long member,List<String> permissions) {}
    final JdbcTemplate db;
    private final HttpServletRequest request;
    Access(JdbcTemplate db,HttpServletRequest request){this.db=db;this.request=request;}

    public Scope require(Session session,String permission){
        if(permission!=null && !session.context.equals(request.getHeader("X-Context")))
            throw new ResponseStatusException(CONFLICT,"企业会话已变更，请刷新页面");
        long t=session.tenant;
        var ids=db.queryForList("""
            select m.id from memberships m join users u on u.id=m.user_id join tenants t on t.id=m.tenant_id
            where m.tenant_id=? and m.user_id=? and m.active and u.active and t.active
            """,Long.class,t,session.user);
        if(ids.isEmpty()) throw new ResponseStatusException(FORBIDDEN,"当前成员已停用或无权访问");
        long member=ids.getFirst();
        var grants=db.queryForList("""
            select distinct p.permission from member_roles r join role_permissions p
            on p.tenant_id=r.tenant_id and p.role_id=r.role_id where r.tenant_id=? and r.member_id=?
            """,String.class,t,member);
        if(permission!=null && !grants.contains(permission)) throw new ResponseStatusException(FORBIDDEN,"没有此操作权限");
        return new Scope(t,member,grants);
    }
}
