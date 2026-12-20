package cn.flowforge.identity;

import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
class Accounts {
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder encoder=new BCryptPasswordEncoder(12);
    Accounts(JdbcTemplate db){this.db=db;}

    @Transactional
    public long register(String company,String email,String password){
        if(password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length>72)
            throw new ResponseStatusException(BAD_REQUEST,"密码不能超过 72 字节");
        db.update("insert into users(email,password_hash) values(?,?)",email,encoder.encode(password));
        long uid=lastId();
        db.update("insert into tenants(code,name) values(?,?)",UUID.randomUUID().toString(),company.strip());
        long t=lastId();
        db.update("insert into memberships(tenant_id,user_id) values(?,?)",t,uid);
        long member=lastId();
        long admin=addRole(t,"ADMIN","企业管理员",List.of("org.manage","product.read","product.write","warehouse.read","warehouse.write","supplier.read","supplier.write","customer.read","customer.write","purchase.write","purchase.all","sales.write","sales.all","inventory.read","audit.read"));
        db.update("insert into member_roles values(?,?,?)",t,member,admin);
        addRole(t,"STORE","仓管",List.of("product.read","product.write","warehouse.read","warehouse.write","inventory.read","inventory.post"));
        addRole(t,"AUDIT","审计员",List.of("product.read","warehouse.read","supplier.read","customer.read","purchase.all","sales.all","inventory.read","audit.read"));
        addRole(t,"BUY","采购员",List.of("product.read","warehouse.read","supplier.read","supplier.write","purchase.write"));
        addRole(t,"SELL","销售员",List.of("product.read","warehouse.read","customer.read","customer.write","sales.write"));
        addRole(t,"LEAD","主管",List.of("product.read"));
        addRole(t,"FINANCE","财务",List.of("product.read"));
        return uid;
    }

    long lastId(){return db.queryForObject("select last_insert_id()",Long.class);}

    long addRole(long t,String code,String name,List<String> permissions){
        db.update("insert into roles(tenant_id,code,name) values(?,?,?)",t,code,name.strip());
        long role=lastId();
        grant(t,role,permissions);
        return role;
    }

    void grant(long t,long role,List<String> permissions){
        var effective=new HashSet<>(permissions);
        for(String key:List.of("warehouse","supplier","customer"))
            if(effective.contains(key+".write"))effective.add(key+".read");
        if(effective.contains("purchase.write"))effective.addAll(List.of("warehouse.read","supplier.read"));
        if(effective.contains("sales.write"))effective.addAll(List.of("warehouse.read","customer.read"));
        if(effective.contains("inventory.post"))effective.add("inventory.read");
        if(effective.contains("inventory.read"))effective.add("warehouse.read");
        if(!db.queryForList("select code from permissions",String.class).containsAll(permissions)
            || !permissions.contains("product.read"))
            throw new ResponseStatusException(BAD_REQUEST,"角色须包含商品查看权限，且权限必须有效");
        for(String p:effective) db.update("insert into role_permissions values(?,?,?)",t,role,p);
    }

    long login(String email,String password){
        var users=db.queryForList("select id,password_hash from users where email=? and active",email);
        if(users.isEmpty() || !encoder.matches(password,(String)users.getFirst().get("password_hash")))
            throw new ResponseStatusException(UNAUTHORIZED,"邮箱或密码错误");
        return (Long) users.getFirst().get("id");
    }

    List<Map<String,Object>> tenants(long uid){
        return db.queryForList("""
            select cast(t.id as char) id,t.name from tenants t join memberships m on t.id=m.tenant_id
            join users u on u.id=m.user_id where m.user_id=? and t.active and m.active and u.active order by t.id
            """,uid);
    }
}
