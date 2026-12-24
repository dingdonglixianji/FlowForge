package cn.flowforge.workflow;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import cn.flowforge.orders.Orders;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(readOnly=true)
public class Workspace {
    private final Access access;
    private final JdbcTemplate db;
    private final Orders orders;
    private final ApprovalQueries tasks;
    Workspace(Access access,JdbcTemplate db,Orders orders,ApprovalQueries tasks){
        this.access=access;this.db=db;this.orders=orders;this.tasks=tasks;
    }

    @GetMapping("/dashboard")
    public Object dashboard(@AuthenticationPrincipal Session s){
        var a=access.require(s,"product.read");
        var result=new HashMap<String,Object>();
        result.put("pending",tasks.pending(a));
        result.put("unread",unread(a));
        orders.pending(Orders.Kind.PURCHASE,a).ifPresent(n->result.put("receive",n));
        orders.pending(Orders.Kind.SALE,a).ifPresent(n->result.put("ship",n));
        if(a.permissions().contains("inventory.read"))
            result.put("days",db.queryForList("""
                with recursive days(d) as (
                  select date(utc_timestamp()+interval 8 hour)-interval 6 day
                  union all select d+interval 1 day from days where d<date(utc_timestamp()+interval 8 hour)
                )
                select date_format(d,'%Y-%m-%d') as dayLabel,
                  coalesce(t.inbound,0) inbound,coalesce(t.outbound,0) outbound
                from days left join (
                  select date(created_at+interval 8 hour) local_day,
                    sum(if(delta>0,delta,0)) inbound,sum(if(delta<0,-delta,0)) outbound
                  from stock_movements
                  where tenant_id=?
                    and created_at>=date(utc_timestamp()+interval 8 hour)-interval 6 day-interval 8 hour
                    and created_at<date(utc_timestamp()+interval 8 hour)+interval 16 hour
                  group by local_day
                ) t on t.local_day=d order by d
                """,a.tenant()));
        return result;
    }

    private long unread(Access.Scope a){
        return db.queryForObject("select count(*) from notifications where tenant_id=? and recipient=? and read_at is null",
                Long.class,a.tenant(),a.member());
    }

    private Map<String,Object> page(String fields,String from,List<Object> args,int page,int size){
        if(page<1||size<1||size>100)throw new ResponseStatusException(BAD_REQUEST,"分页参数错误");
        var result=new HashMap<String,Object>();
        result.put("total",db.queryForObject("select count(*) "+from,Long.class,args.toArray()));
        args.add(size);args.add((page-1L)*size);
        result.put("items",db.queryForList(fields+from+" order by n.id desc limit ? offset ?",args.toArray()));
        return result;
    }

    @GetMapping("/notifications")
    public Object inbox(@AuthenticationPrincipal Session s,@RequestParam(defaultValue="false") boolean onlyUnread,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){
        var a=access.require(s,"product.read");
        var result=page("""
            select cast(n.id as char) id,message,read_at is not null as seen,
                date_format(created_at,'%Y-%m-%dT%H:%i:%sZ') createdAt
            ""","from notifications n where tenant_id=? and recipient=?"+(onlyUnread?" and read_at is null":""),
            new ArrayList<>(List.of(a.tenant(),a.member())),page,size);
        result.put("unread",unread(a));
        return result;
    }

    @Transactional
    @PostMapping("/notifications/{id}/read")
    public void read(@AuthenticationPrincipal Session s,@PathVariable long id){
        var a=access.require(s,"product.read");
        if(db.queryForList("select id from notifications where tenant_id=? and recipient=? and id=? for update",
                a.tenant(),a.member(),id).isEmpty())throw new ResponseStatusException(NOT_FOUND,"通知不存在");
        db.update("update notifications set read_at=current_timestamp where tenant_id=? and recipient=? and id=? and read_at is null",
                a.tenant(),a.member(),id);
    }

    @GetMapping("/audit-logs")
    public Object audit(@AuthenticationPrincipal Session s,@RequestParam(defaultValue="") String action,
            @RequestParam(defaultValue="") String actor,@RequestParam(defaultValue="") String resource,
            @RequestParam(defaultValue="") String traceId,
            @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){
        var a=access.require(s,"audit.read");
        // Only server-generated event metadata. Never serialize requests or session data.
        return page("""
            select cast(n.id as char) id,u.email actor,n.action,n.resource,n.trace_id traceId,
                date_format(n.created_at,'%Y-%m-%dT%H:%i:%sZ') createdAt
            ""","""
            from audit_logs n join memberships m on m.tenant_id=n.tenant_id and m.id=n.actor
            join users u on u.id=m.user_id where n.tenant_id=? and (?='' or n.action=?)
            and locate(?,u.email)>0 and locate(?,n.resource)>0 and (?='' or n.trace_id=?)
            """,new ArrayList<>(List.of(a.tenant(),action,action,actor,resource,traceId,traceId)),page,size);
    }
}
