package cn.flowforge.orders;

import cn.flowforge.identity.Access.Scope;
import com.fasterxml.jackson.databind.*;
import java.util.function.Supplier;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Component
public class Idempotency {
    private final JdbcTemplate db;
    private final ObjectMapper json;
    public Idempotency(JdbcTemplate db,ObjectMapper json){this.db=db;this.json=json;}

    private String encode(Object value){
        try{return json.writeValueAsString(value);}
        catch(Exception e){throw new IllegalStateException(e);}
    }

    @Transactional(propagation=Propagation.MANDATORY)
    public JsonNode run(Scope a,String operation,String key,long id,Object body,Supplier<Object> action){
        if(key==null||!key.matches("[!-~]{1,128}"))
            throw new ResponseStatusException(BAD_REQUEST,"请提供有效的 Idempotency-Key");
        long t=a.tenant(),m=a.member();
        String request=encode(List.of(id,body));
        // The unique key serializes identical calls. Rollback also releases the reservation.
        db.update("""
            insert into idempotency_records(tenant_id,actor,operation,request_key,request_hash)
            values(?,?,?,?,sha2(?,256)) on duplicate key update request_key=request_key
            """,t,m,operation,key,request);
        var row=db.queryForMap("""
            select request_hash=sha2(?,256) same_request,result from idempotency_records
            where tenant_id=? and actor=? and operation=? and request_key=? for update
            """,request,t,m,operation,key);
        if(!"1".equals(row.get("same_request").toString()))
            throw new ResponseStatusException(CONFLICT,"相同幂等键不能用于其他请求");
        String response=(String)row.get("result");
        if(response==null){
            response=encode(action.get());
            db.update("""
                update idempotency_records set result=? where tenant_id=? and actor=? and operation=? and request_key=?
                """,response,t,m,operation,key);
        }
        try{return json.readTree(response);}
        catch(Exception e){throw new IllegalStateException(e);}
    }
}
