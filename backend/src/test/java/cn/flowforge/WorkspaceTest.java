package cn.flowforge;

import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@AutoConfigureMockMvc
class WorkspaceTest extends ApiFixture {
    @Test void scopeAndProjection() throws Exception {
        var a=new Client();
        var b=new Client();
        account(a);
        var email=account(b);
        String tenant=a.read("me").get("tenantId").asText();
        String other=b.read("me").get("tenantId").asText();
        var roles=new HashMap<String,String>();
        for(var r:a.read("roles").get("items"))roles.put(r.get("code").asText(),r.get("id").asText());
        a.post("members",new Member(email,new String[]{roles.get("LEAD")},true));
        publish(a,roles.get("LEAD"),roles.get("FINANCE"),10000);
        assertEquals(7,a.read("dashboard").get("days").size());
        assertEquals(0,b.read("audit-logs").get("total").asInt());
        var event=a.read("audit-logs?action=PUBLISH").at("/items/0");
        assertEquals(Set.of("id","actor","action","resource","traceId","createdAt"),event.properties().stream()
            .map(Map.Entry::getKey).collect(java.util.stream.Collectors.toSet()));
        assertEquals(1,a.read("audit-logs?traceId="+event.get("traceId").asText()).get("total").asInt());
        a.call("GET","audit-logs?page=0",null,400);
        b.post("me/active-tenant",new Switch(tenant));
        b.call("GET","audit-logs",null,403);
        assertFalse(b.read("dashboard").has("days"));
        assertFalse(b.read("dashboard").has("receive"));
        db.update("insert into notifications(tenant_id,recipient,message) select tenant_id,id,'test' from memberships where tenant_id=? and user_id=(select id from users where email=?)",tenant,email);
        assertEquals(0,a.read("notifications").get("total").asInt());
        String path="notifications/"+first(b,"notifications")+"/read";
        a.call("POST",path,Map.of(),404);
        assertEquals(1,b.read("dashboard").get("unread").asInt());
        b.post(path,Map.of());
        b.post(path,Map.of());
        assertEquals(0,b.read("notifications?onlyUnread=true").get("total").asInt());
        b.post("me/active-tenant",new Switch(other));
        b.call("POST",path,Map.of(),404);
        assertEquals(0,b.read("notifications").get("total").asInt());
    }
}
