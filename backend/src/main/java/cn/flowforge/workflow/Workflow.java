package cn.flowforge.workflow;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Stream;
import org.flowable.engine.ProcessEngine;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1/workflows")
public class Workflow {
    public record Design(@NotNull @DecimalMin("0.01") @Digits(integer=16,fraction=2) BigDecimal threshold,
            @NotEmpty @Size(max=10) List<@NotNull @Positive Long> low,
            @NotEmpty @Size(max=10) List<@NotNull @Positive Long> high){
        List<Long> route(BigDecimal amount){return amount.compareTo(threshold)<0?low:high;}
        Map<String,Object> view(){return Map.of("threshold",threshold.toPlainString(),
            "low",low.stream().map(String::valueOf).toList(),"high",high.stream().map(String::valueOf).toList());}
    }
    private final JdbcTemplate db;
    private final ProcessEngine engine;
    private final Access access;
    private final ObjectMapper json;
    public Workflow(JdbcTemplate db,ProcessEngine engine,Access access,ObjectMapper json){
        this.db=db;this.engine=engine;this.access=access;this.json=json;
    }
    String encode(Object obj){
        try{return json.writeValueAsString(obj);}catch(Exception e){throw new IllegalStateException(e);}
    }
    <T> T decode(String content,Class<T> type){
        try{return json.readValue(content,type);}catch(Exception e){throw new IllegalStateException(e);}
    }
    private void validate(long t,Design d){
        for(long role:Stream.concat(d.low.stream(),d.high.stream()).distinct().toList())
            if(db.queryForList("select id from roles where tenant_id=? and id=?",t,role).isEmpty())
                throw new ResponseStatusException(BAD_REQUEST,"审批角色无效");
    }
    @GetMapping
    public Object versions(@AuthenticationPrincipal Session s){
        long t=access.require(s,"org.manage").tenant();
        var rows=db.queryForList("""
            select cast(id as char) id,version,design,date_format(published_at,'%Y-%m-%dT%H:%i:%sZ') publishedAt
            from workflow_versions where tenant_id=? order by version desc,id desc
            """,t);
        rows.forEach(r->r.put("design",decode(r.get("design").toString(),Design.class).view()));
        return Map.of("items",rows,"total",rows.size());
    }
    @PostMapping
    @Transactional
    public Object draft(@AuthenticationPrincipal Session s,@Valid @RequestBody Design d){
        var a=access.require(s,"org.manage");
        validate(a.tenant(),d);
        // MySQL JSON may normalize numeric literals through double. Preserve cents and BIGINT identifiers as strings.
        db.update("insert into workflow_versions(tenant_id,design,created_by) values(?,?,?)",a.tenant(),encode(d.view()),a.member());
        return Map.of("id",db.queryForObject("select last_insert_id()",String.class));
    }
    @PostMapping("/{id}/publish")
    @Transactional(isolation=Isolation.READ_COMMITTED)
    public Object publish(@AuthenticationPrincipal Session s,@PathVariable long id){
        long t=s.tenant();
        db.queryForObject("select id from tenants where id=? for update",Long.class,t);
        var a=access.require(s,"org.manage");
        var rows=db.queryForList("select version,design from workflow_versions where tenant_id=? and id=?",t,id);
        if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"流程不存在");
        if(rows.getFirst().get("version")!=null)throw new ResponseStatusException(CONFLICT,"该版本已发布");
        Design d=decode(rows.getFirst().get("design").toString(),Design.class);
        validate(t,d);
        int v=db.queryForObject("select coalesce(max(version),0)+1 from workflow_versions where tenant_id=?",Integer.class,t);
        var repo=engine.getRepositoryService();
        var dep=repo.createDeployment().tenantId(""+t).name("采购审批 V"+v).addString("purchase.bpmn20.xml",xml(d)).deploy();
        String definition=repo.createProcessDefinitionQuery().processDefinitionTenantId(""+t)
                .deploymentId(dep.getId()).singleResult().getId();
        db.update("""
            update workflow_versions set version=?,definition_id=?,published_at=now(),published_by=?
            where tenant_id=? and id=?
            """,v,definition,a.member(),t,id);
        audit(a,"PUBLISH","workflow/"+id);
        return Map.of("version",v);
    }
    void audit(Scope a,String action,String resource){
        db.update("insert into audit_logs(tenant_id,actor,action,resource,trace_id) values(?,?,?,?,?)",
                a.tenant(),a.member(),action,resource,UUID.randomUUID().toString());
    }

    // The two ordered paths cannot create cycles or inject arbitrary expressions.
    private String xml(Design d){
        var b=new StringBuilder("""
            <definitions xmlns="http://www.omg.org/spec/BPMN/20100524/MODEL"
             xmlns:flowable="http://flowable.org/bpmn" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
             targetNamespace="urn:flowforge">
             <process id="purchase" name="采购审批" isExecutable="true">
             <startEvent id="start"/><sequenceFlow id="begin" sourceRef="start" targetRef="amount"/>
             <exclusiveGateway id="amount" default="toL0"/>
             <endEvent id="end"/>
            """);
        path(b,"H",d.high,d.threshold.movePointRight(2).longValueExact());
        path(b,"L",d.low,null);
        return b.append("</process></definitions>").toString();
    }
    private void path(StringBuilder b,String prefix,List<Long> roles,Long limit){
        String prev="amount";
        for(int i=0;i<roles.size();i++){
            String node=prefix+i;
            b.append("<userTask id=\""+node+"\" name=\"审批\" flowable:candidateGroups=\"r"+roles.get(i)+"\"/>");
            b.append("<sequenceFlow id=\"to"+node+"\" sourceRef=\""+prev+"\" targetRef=\""+node+"\">");
            if(i==0&&limit!=null)b.append("<conditionExpression xsi:type=\"tFormalExpression\"><![CDATA[${cents >= "+limit+"}]]></conditionExpression>");
            b.append("</sequenceFlow>");
            prev=node;
        }
        b.append("<sequenceFlow id=\"exit"+prefix+"\" sourceRef=\""+prev+"\" targetRef=\"end\"/>");
    }
}
