package cn.flowforge.workflow;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.*;
import cn.flowforge.procurement.Purchases;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.flowable.engine.ProcessEngine;
import org.flowable.task.api.Task;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(isolation=Isolation.READ_COMMITTED)
public class Approvals {
    public record Change(@NotNull @PositiveOrZero Integer version){}
    public enum Choice {APPROVE,REJECT}
    public record Decision(@NotNull Choice decision,@Size(max=500) String comment){}
    private final JdbcTemplate db;
    private final Access access;
    private final Purchases purchases;
    private final Workflow workflow;
    private final ProcessEngine engine;
    public Approvals(JdbcTemplate db,Access access,Purchases purchases,Workflow workflow,ProcessEngine engine){
        this.db=db;this.access=access;this.purchases=purchases;this.workflow=workflow;this.engine=engine;
    }
    private record Order(long tenant,long id,long owner,String no,String status,int version,BigDecimal amount){}
    private record Run(long id,String instance){}
    private ResponseStatusException missing(){return new ResponseStatusException(NOT_FOUND,"单据或任务不存在");}
    private ResponseStatusException conflict(){return new ResponseStatusException(CONFLICT,"单据或任务已变更，请刷新");}
    private Order lock(long t,long id){
        var rows=db.query("""
            select created_by,order_no,status,version,amount from purchase_orders where tenant_id=? and id=? for update
            """,(r,i)->new Order(t,id,r.getLong(1),r.getString(2),r.getString(3),r.getInt(4),r.getBigDecimal(5)),t,id);
        if(rows.isEmpty())throw missing();
        return rows.getFirst();
    }
    private Scope authorize(Session s,String permission){
        // Organization writes take an exclusive lock on this same row.
        db.queryForObject("select id from tenants where id=? for share",Long.class,s.tenant());
        return access.require(s,permission);
    }
    private Run current(Order o){
        var result=db.query("""
            select id,instance_id from approval_runs where tenant_id=? and order_id=? and status='IN_REVIEW'
            """,(r,i)->new Run(r.getLong(1),r.getString(2)),o.tenant,o.id);
        if(result.size()!=1||!o.status.equals("IN_REVIEW"))throw conflict();
        return result.getFirst();
    }
    private void transition(Order o,String status,Run run,long actor){
        if(db.update("""
            update purchase_orders set status=?,version=version+1,updated_by=?
            where tenant_id=? and id=? and status=? and version=?
            """,status,actor,o.tenant,o.id,o.status,o.version)!=1)throw conflict();
        if(run!=null)db.update("update approval_runs set status=? where tenant_id=? and id=?",status,o.tenant,run.id);
    }
    private void log(Scope a,Order o,Run run,String action,String task,String comment){
        db.update("""
            insert into approval_actions(tenant_id,run_id,actor,action,task_id,comment) values(?,?,?,?,?,?)
            """,o.tenant,run.id,a.member(),action,task,comment);
        workflow.audit(a,action,"purchase/"+o.id+"/run/"+run.id);
    }
    private void notify(Order o,long member,String message){
        db.update("insert into notifications(tenant_id,recipient,message) values(?,?,?)",o.tenant,member,o.no+" "+message);
    }
    private List<Long> candidates(Order o,long role){
        var ids=db.queryForList("""
            select m.id from memberships m join users u on u.id=m.user_id
            join member_roles r on r.tenant_id=m.tenant_id and r.member_id=m.id
            where m.tenant_id=? and m.active and u.active and r.role_id=? and m.id<>?
            """,Long.class,o.tenant,role,o.owner);
        if(ids.isEmpty())throw new ResponseStatusException(CONFLICT,"审批路径中没有可用的非本人审批人，请检查角色成员");
        return ids;
    }
    private Task active(Order o,Run run){
        return engine.getTaskService().createTaskQuery().taskTenantId(""+o.tenant)
                .processInstanceId(run.instance).active().singleResult();
    }
    private long role(Task task){
        return engine.getTaskService().getIdentityLinksForTask(task.getId()).stream()
                .filter(l->"candidate".equals(l.getType())&&l.getGroupId()!=null)
                .mapToLong(l->Long.parseLong(l.getGroupId().substring(1))).findFirst().orElseThrow();
    }
    private void enqueue(Order o,Run run,Task task){
        if(task==null)throw conflict();
        long role=role(task);
        var members=candidates(o,role);
        if(db.update("""
            insert into approval_tasks(tenant_id,task_id,run_id,role_id,role_name)
            select tenant_id,?,?,id,name from roles where tenant_id=? and id=?
            """,task.getId(),run.id,o.tenant,role)!=1)throw conflict();
        for(long member:members)notify(o,member,"有新的采购审批待办");
    }

    @PostMapping("/purchases/{id}/{action:submit|withdraw|revise}")
    public void change(@AuthenticationPrincipal Session s,@PathVariable long id,@PathVariable String action,
                       @RequestBody @Valid Change body){
        var a=authorize(s,"purchase.write");
        Order o=lock(a.tenant(),id);
        if(o.owner!=a.member())throw missing();
        if(o.version!=body.version)throw conflict();
        switch(action){
            case "submit" -> submit(s,a,o);
            case "withdraw" -> {
                Run run=current(o);
                Task task=active(o,run);
                if(task==null)throw conflict();
                close(o,run,task.getId(),"WITHDRAWN",a.member());
                log(a,o,run,"WITHDRAW",task.getId(),"");
                notify(o,o.owner,"已撤回");
            }
            case "revise" -> {
                if(!Set.of("REJECTED","WITHDRAWN").contains(o.status))throw conflict();
                transition(o,"DRAFT",null,a.member());
                workflow.audit(a,"REVISE","purchase/"+id);
            }
            default -> throw missing();
        }
    }
    private void submit(Session s,Scope a,Order o){
        if(!o.status.equals("DRAFT"))throw conflict();
        var versions=db.queryForList("""
            select id,design,definition_id from workflow_versions where tenant_id=? and version is not null
            order by version desc limit 1
            """,o.tenant);
        if(versions.isEmpty())throw new ResponseStatusException(CONFLICT,"请先发布采购审批流程");
        var v=versions.getFirst();
        var design=workflow.decode(v.get("design").toString(),Workflow.Design.class);
        for(long role:design.route(o.amount))candidates(o,role);
        var refs=db.queryForList("""
            select p.active as productActive,w.active as warehouseActive,s.active as supplierActive
            from purchase_orders o join purchase_items i on i.tenant_id=o.tenant_id and i.order_id=o.id
            join products p on p.tenant_id=i.tenant_id and p.id=i.product_id
            join warehouses w on w.tenant_id=o.tenant_id and w.id=o.warehouse_id
            join partners s on s.tenant_id=o.tenant_id and s.id=o.supplier_id and s.kind='SUPPLIER'
            where o.tenant_id=? and o.id=? for share
            """,o.tenant,o.id);
        if(refs.isEmpty()||refs.stream().anyMatch(r->r.containsValue(false)))
            throw new ResponseStatusException(CONFLICT,"单据引用了停用资料，请修改后提交");
        String snapshot=workflow.encode(purchases.detail(s,o.id));
        int round=db.queryForObject("select coalesce(max(round_no),0)+1 from approval_runs where tenant_id=? and order_id=?",
                Integer.class,o.tenant,o.id);
        String def=v.get("definition_id").toString();
        if(engine.getRepositoryService().createProcessDefinitionQuery().processDefinitionTenantId(""+o.tenant)
                .processDefinitionId(def).active().count()!=1)throw conflict();
        var instance=engine.getRuntimeService().startProcessInstanceById(def,o.no+"-"+round,
            Map.of("cents",o.amount.movePointRight(2).longValueExact()));
        db.update("""
            insert into approval_runs(tenant_id,order_id,workflow_id,round_no,instance_id,snapshot,status)
            values(?,?,?,?,?,?,'IN_REVIEW')
            """,o.tenant,o.id,v.get("id"),round,instance.getId(),snapshot);
        var run=new Run(db.queryForObject("select last_insert_id()",Long.class),instance.getId());
        enqueue(o,run,active(o,run));
        transition(o,"IN_REVIEW",run,a.member());
        log(a,o,run,"SUBMIT",null,"");
    }
    private void close(Order o,Run run,String task,String status,long actor){
        engine.getRuntimeService().deleteProcessInstance(run.instance,status);
        disable(o,run,task);
        transition(o,status,run,actor);
    }
    private void disable(Order o,Run run,String task){
        if(db.update("update approval_tasks set active=false where tenant_id=? and run_id=? and task_id=? and active",
                o.tenant,run.id,task)!=1)throw conflict();
    }

    @PostMapping("/tasks/{id}/decision")
    public void decide(@AuthenticationPrincipal Session s,@PathVariable String id,@Valid @RequestBody Decision body){
        var a=authorize(s,"product.read");
        var ids=db.queryForList("""
            select r.order_id from approval_tasks t join approval_runs r on r.tenant_id=t.tenant_id and r.id=t.run_id
            where t.tenant_id=? and t.task_id=?
            """,Long.class,a.tenant(),id);
        if(ids.isEmpty())throw missing();
        Order o=lock(a.tenant(),ids.getFirst());
        Run run=current(o);
        Task task=active(o,run);
        if(task==null||!task.getId().equals(id))throw conflict();
        if(o.owner==a.member()||!candidates(o,role(task)).contains(a.member()))
            throw new ResponseStatusException(FORBIDDEN,"禁止自审或处理未分配给你的任务");
        String comment=Objects.toString(body.comment,"").strip();
        if(body.decision==Choice.REJECT){
            if(comment.isBlank())throw new ResponseStatusException(BAD_REQUEST,"拒绝必须填写原因");
            close(o,run,id,"REJECTED",a.member());
            notify(o,o.owner,"已拒绝");
        }else{
            disable(o,run,id);
            engine.getTaskService().complete(id);
            Task next=active(o,run);
            if(next!=null)enqueue(o,run,next);
            else if(engine.getRuntimeService().createProcessInstanceQuery().processInstanceTenantId(""+o.tenant)
                    .processInstanceId(run.instance).count()!=0)throw conflict();
            transition(o,next==null?"APPROVED":"IN_REVIEW",run,a.member());
            notify(o,o.owner,next==null?"已批准":"节点已通过，等待下一步审批");
        }
        log(a,o,run,body.decision.name(),id,comment);
    }
}
