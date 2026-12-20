package cn.flowforge.workflow;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import org.flowable.engine.ProcessEngine;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import java.util.*;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1")
class ApprovalQueries {
    private final Access access;
    private final JdbcTemplate db;
    private final Workflow workflow;
    private final ProcessEngine engine;
    ApprovalQueries(Access access,JdbcTemplate db,Workflow workflow,ProcessEngine engine){
        this.access=access;this.db=db;this.workflow=workflow;this.engine=engine;
    }
    enum View {PENDING,DONE,MINE}
    private static final String BASE="""
        select r.id runId,r.round_no roundNo,r.snapshot,r.status,v.version,
        date_format(r.created_at,'%Y-%m-%dT%H:%i:%sZ') startedAt
        from approval_runs r join workflow_versions v on v.tenant_id=r.tenant_id and v.id=r.workflow_id
        join purchase_orders o on o.tenant_id=r.tenant_id and o.id=r.order_id
        """;
    private static final String PENDING="""
                join approval_tasks t on t.tenant_id=r.tenant_id and t.run_id=r.id
                join member_roles m on m.tenant_id=t.tenant_id and m.role_id=t.role_id
                where r.tenant_id=? and m.member_id=? and t.active and o.created_by<>m.member_id
                and r.status='IN_REVIEW' and o.status='IN_REVIEW'
                """;
    long pending(Access.Scope a){
        return db.queryForObject("select count(*) "+BASE.substring(BASE.indexOf("from approval_runs"))+PENDING,
            Long.class,a.tenant(),a.member());
    }
    @GetMapping("/tasks")
    Object tasks(@AuthenticationPrincipal Session s,@RequestParam(defaultValue="PENDING") View view,
                 @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){
        var a=access.require(s,"product.read");
        if(page<1||size<1||size>100)throw new ResponseStatusException(BAD_REQUEST,"分页参数错误");
        String where=switch(view){
            case MINE -> " where r.tenant_id=? and o.created_by=?";
            case DONE -> """
                where r.tenant_id=? and exists(select 1 from approval_actions h
                where h.tenant_id=r.tenant_id and h.run_id=r.id and h.actor=? and h.action in ('APPROVE','REJECT'))
                """;
            case PENDING -> PENDING;
        };
        String sql=view==View.PENDING?BASE.replace("select r.id","select t.task_id taskId,t.role_name roleName,r.instance_id instanceId,r.id"):BASE;
        var rows=db.queryForList(sql+where+" order by r.id desc limit ? offset ?",a.tenant(),a.member(),size,(page-1L)*size);
        if(view==View.PENDING&&!rows.isEmpty()){
            var ids=rows.stream().map(r->r.get("taskId").toString()).toList();
            var active=engine.getTaskService().createTaskQuery().taskTenantId(""+a.tenant()).active()
                .taskIds(ids).list().stream().collect(Collectors.toMap(t->t.getId(),t->t.getProcessInstanceId()));
            rows.removeIf(row->!row.remove("instanceId").equals(active.get(row.get("taskId"))));
        }
        Long total=db.queryForObject("select count(*) "+BASE.substring(BASE.indexOf("from approval_runs"))+where,Long.class,a.tenant(),a.member());
        return Map.of("items",hydrate(a.tenant(),rows),"total",total);
    }

    @GetMapping("/purchases/{id}/history")
    Object history(@AuthenticationPrincipal Session s,@PathVariable long id){
        var a=access.require(s,"product.read");
        if(db.queryForList("select id from purchase_orders where tenant_id=? and id=? and (? or created_by=?)",
                a.tenant(),id,a.permissions().contains("purchase.all"),a.member()).isEmpty())
            throw new ResponseStatusException(NOT_FOUND,"采购单不存在");
        var rows=db.queryForList(BASE+" where r.tenant_id=? and o.id=? order by r.round_no desc",a.tenant(),id);
        return hydrate(a.tenant(),rows);
    }

    private Object hydrate(long tenant,List<Map<String,Object>> rows){
        if(rows.isEmpty())return rows;
        var params=new ArrayList<Object>();
        params.add(tenant);
        rows.forEach(r->params.add(r.get("runId")));
        var actions=db.queryForList("""
            select h.run_id runId,h.action,h.comment,u.email actor,t.role_name roleName,
            date_format(h.created_at,'%Y-%m-%dT%H:%i:%sZ') happenedAt
            from approval_actions h join memberships m on m.tenant_id=h.tenant_id and m.id=h.actor
            join users u on u.id=m.user_id
            left join approval_tasks t on t.tenant_id=h.tenant_id and t.task_id=h.task_id
            where h.tenant_id=? and h.run_id in (
            """+String.join(",",Collections.nCopies(rows.size(),"?"))+") order by h.id",params.toArray())
            .stream().collect(Collectors.groupingBy(h->h.remove("runId")));
        for(var row:rows){
            Object id=row.get("runId");
            row.put("runId",id.toString());
            row.put("actions",actions.getOrDefault(id,List.of()));
            row.put("snapshot",workflow.decode(row.get("snapshot").toString(),Map.class));
        }
        return rows;
    }
}
