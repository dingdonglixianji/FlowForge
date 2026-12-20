package cn.flowforge;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.HttpMethod;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc

class IsolationTest extends ApiFixture {
    @Test void approval() throws Exception{
        Client a=new Client(),b=new Client(),lead=new Client(),second=new Client(),fin=new Client();
        account(a);account(b);
        String tenant=a.read("me").get("tenantId").asText();
        var target=new Switch(tenant);
        var roles=a.read("roles");
        String l=roles.at("/items/5/id").asText(), f=roles.at("/items/6/id").asText();
        a.post("warehouses",entry(null,true));a.post("partners",entry("SUPPLIER",true));
        a.post("products",new Product("P","物料","件",true,0));
        String p=first(a,"products");
        var draft=new HashMap<String,Object>();
        draft.put("supplierId",first(a,"partners?kind=SUPPLIER"));draft.put("warehouseId",first(a,"warehouses"));
        draft.put("items",List.of(Map.of("productId",p,"qty",1,"unitPrice","9999.99")));
        String low="purchases/"+a.post("purchases",draft).get("id").asText();
        var v0=Map.of("version",0);
        a.call("POST",low+"/submit",v0,409);
        a.call("POST","workflows",Map.of("threshold",1,"low",List.of(l),"high",List.of(first(b,"roles"))),400);
        b.call("POST",publish(a,l,f,10000),Map.of(),404);
        var bRoles=b.read("roles");
        publish(b,bRoles.at("/items/5/id").asText(),bRoles.at("/items/6/id").asText(),5000);
        assertEquals(1,a.read("workflows").get("total").asInt());
        var self=a.read("members").at("/items/0");
        a.call("PUT","members/"+self.get("id").asText(),new Member(self.get("email").asText(),
                new String[]{roles.at("/items/0/id").asText(),l},true),200);
        a.call("POST",low+"/submit",v0,409);
        String financeEmail=account(fin);
        for(Client c:List.of(lead,second,fin)){
            a.post("members",new Member(c==fin?financeEmail:account(c),new String[]{c==fin?f:l},true));
            c.post("me/active-tenant",target);
        }
        lead.call("GET","workflows",null,403);
        a.post(low+"/submit",v0);
        assertEquals(0,a.read("tasks").get("total").asInt());
        String task="tasks/"+lead.read("tasks").at("/items/0/taskId").asText()+"/decision";
        var yes=Map.of("decision","APPROVE");
        a.call("POST",task,yes,403);fin.call("POST",task,yes,403);
        b.call("POST",task,yes,404);b.call("GET",low+"/history",null,404);
        assertEquals(0,b.read("tasks").get("total").asInt());
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)){
            var gate=new java.util.concurrent.CyclicBarrier(2);
            var results=List.of(lead,second).stream().map(c->pool.submit(()->{
                gate.await();return c.call("POST",task,yes,0).asInt();
            })).toList();
            assertEquals(Set.of(200,409),Set.of(results.get(0).get(),results.get(1).get()));
        }
        assertEquals("APPROVED",a.read(low).get("status").asText());
        assertEquals(2,a.read(low+"/history").get(0).get("actions").size());
        draft.put("items",List.of(Map.of("productId",p,"qty",1,"unitPrice","10000.00")));
        String high="purchases/"+a.post("purchases",draft).get("id").asText();
        a.post(high+"/submit",v0);
        publish(a,l,f,20000);
        String h="tasks/"+lead.read("tasks").at("/items/0/taskId").asText()+"/decision";
        String fm="members/"+a.read("members").at("/items/3/id").asText();
        a.call("PUT",fm,new Member(financeEmail,new String[]{f},false),200);
        lead.call("POST",h,yes,409);
        assertEquals(1,a.read(high+"/history").at("/0/actions").size());
        assertEquals(1,lead.read("tasks").get("total").asInt());
        a.call("PUT",fm,new Member(financeEmail,new String[]{f},true),200);
        lead.post(h,yes);
        assertEquals("IN_REVIEW",a.read(high).get("status").asText());
        var pending=fin.read("tasks").at("/items/0");
        assertEquals(1,pending.get("version").asInt());
        String ft="tasks/"+pending.get("taskId").asText()+"/decision";
        fin.call("POST",ft,Map.of("decision","REJECT"),400);
        fin.post(ft,Map.of("decision","REJECT","comment","需补充报价"));
        fin.call("POST",ft,yes,409);
        assertEquals("REJECTED",a.read(high).get("status").asText());
        assertEquals(1,fin.read("tasks?view=DONE").get("total").asInt());
        a.post(high+"/revise",Map.of("version",3));
        a.post(high+"/submit",Map.of("version",4));
        String old="tasks/"+lead.read("tasks").at("/items/0/taskId").asText()+"/decision";
        a.post(high+"/withdraw",Map.of("version",5));
        lead.call("POST",old,yes,409);
        a.post(high+"/revise",Map.of("version",6));
        draft.put("version",7);draft.put("note","新报价");
        a.call("PATCH",high,draft,200);
        a.post(high+"/submit",Map.of("version",8));
        lead.post("tasks/"+firstTask(lead)+"/decision",yes);
        assertEquals("APPROVED",a.read(high).get("status").asText());
        var history=a.read(high+"/history");
        assertEquals(3,history.size());assertEquals(2,history.at("/0/version").asInt());
        assertEquals("WITHDRAWN",history.at("/1/status").asText());
        assertEquals("",history.at("/2/snapshot/note").asText());
        assertEquals("新报价",history.at("/0/snapshot/note").asText());
        assertEquals(4,a.read("tasks?view=MINE").get("total").asInt());
        assertEquals(4,db.queryForObject("select count(*) from audit_logs where tenant_id=? and action='SUBMIT'",Integer.class,tenant));
        assertTrue(db.queryForObject("select count(*) from notifications where tenant_id=?",Integer.class,tenant)>0);
        String max="9999999999999999.99";
        a.post("workflows",Map.of("threshold",max,"low",List.of(l),"high",List.of(f)));
        assertEquals(max,a.read("workflows").at("/items/2/design/threshold").asText());
    }
    String firstTask(Client c)throws Exception{return c.read("tasks").at("/items/0/taskId").asText();}
    @Test void purchasing() throws Exception {
        Client a=new Client(),b=new Client(),buyer=new Client(),audit=new Client();
        account(a);account(b);
        String buyerEmail=account(buyer),auditEmail=account(audit);
        var target=new Switch(a.read("me").get("tenantId").asText());
        var roles=a.read("roles");
        a.post("members",new Member(buyerEmail,new String[]{roles.at("/items/3/id").asText()},true));
        a.post("members",new Member(auditEmail,new String[]{roles.at("/items/2/id").asText()},true));
        buyer.post("me/active-tenant",target);
        audit.post("me/active-tenant",target);
        for(Client c:List.of(a,b)){
            c.post("warehouses",entry(null,true));
            c.post("partners",entry("SUPPLIER",true));
            c.post("partners",entry("CUSTOMER",true));
            c.post("products",new Product("P1","轴承","件",true,0));
            c.post("products",new Product("P2","电缆","米",true,0));
        }
        String w=first(a,"warehouses"),s=first(a,"partners?kind=SUPPLIER");
        String p=first(a,"products"),p2=a.read("products").at("/items/1/id").asText();
        b.call("GET","warehouses/"+w,null,404);
        b.call("PUT","partners/"+s,entry("SUPPLIER",false),404);
        buyer.call("POST","partners",entry("CUSTOMER",true),403);
        buyer.call("PUT","warehouses/"+w,entry(null,false),403);
        a.call("POST","warehouses",entry(null,true),409);
        var line=Map.of("productId",p,"qty",3,"unitPrice","0.10");
        var draft=new HashMap<String,Object>();
        draft.put("supplierId",s); draft.put("warehouseId",w);
        draft.put("items",List.of(line,Map.of("productId",p2,"qty",2,"unitPrice","19.99")));
        var saved=a.post("purchases",draft);
        assertEquals("40.28",saved.get("amount").asText());
        String path="purchases/"+saved.get("id").asText();
        assertEquals("0.30",audit.read(path).at("/items/0/subtotal").asText());
        audit.call("POST","purchases",draft,403);
        buyer.call("GET",path,null,404);
        buyer.call("PATCH",path,draft,404);
        assertEquals(0,buyer.read("purchases").get("total").asInt());
        buyer.post("purchases",draft);
        assertEquals(2,audit.read("purchases").get("total").asInt());
        b.call("GET",path,null,404); b.call("PATCH",path,draft,404);
        assertEquals(0,b.read("purchases").get("total").asInt());
        draft.put("amount","1");a.call("POST","purchases",draft,400);draft.remove("amount");
        draft.put("warehouseId",first(b,"warehouses"));a.call("POST","purchases",draft,404);draft.put("warehouseId",w);
        draft.put("supplierId",first(a,"partners?kind=CUSTOMER"));a.call("POST","purchases",draft,404);
        draft.put("supplierId",first(b,"partners?kind=SUPPLIER"));a.call("POST","purchases",draft,404);
        draft.put("supplierId",s);
        draft.put("items",List.of(Map.of("productId",first(b,"products"),"qty",1,"unitPrice","1")));
        a.call("POST","purchases",draft,404);
        for(Object invalid:List.of(List.of(),List.of(line,line),
                List.of(Map.of("productId",p,"qty",1.5,"unitPrice","1")),
                List.of(Map.of("productId",p,"qty",2,"unitPrice","0.001")),
                List.of(Map.of("productId",p,"qty",2,"unitPrice","9999999999999999.99")))){
            draft.put("items",invalid);a.call("POST","purchases",draft,400);
        }
        draft.put("items",List.of(line));draft.put("version",0);
        assertEquals("0.30",a.call("PATCH",path,draft,200).get("amount").asText());
        a.call("PATCH",path,draft,409);
        a.call("PUT","products/"+p,new Product("P2","已改名","箱",false,0),200);
        a.call("POST","purchases",draft,409);
        draft.put("version",1);a.call("PATCH",path,draft,409);
        assertEquals("电缆",a.read(path).at("/items/0/name").asText());
        draft.put("items",List.of(Map.of("productId",p2,"qty",1,"unitPrice","0")));
        a.call("PUT","partners/"+s,entry("SUPPLIER",false),200);
        a.call("POST","purchases",draft,409);
        var enabled=entry("SUPPLIER",true);enabled.put("version",1);
        a.call("PUT","partners/"+s,enabled,200);
        a.call("PUT","warehouses/"+w,entry(null,false),200);
        a.call("POST","purchases",draft,409);
        assertEquals("0.30",a.read(path).get("amount").asText());
    }

    @Test void boundaries() throws Exception {
        mvc.perform(get("/api/v1/me")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/auth/login")).andExpect(status().isForbidden());
        Client a=new Client(), b=new Client();
        String email=java.util.UUID.randomUUID()+"@example.test";
        var first=a.post("auth/register",new Signup("甲",email,"example123"));
        var second=b.post("auth/register",new Signup("乙",java.util.UUID.randomUUID()+"@example.test","example123"));
        var target=new Switch(second.get("tenantId").asText());
        a.call("POST","me/active-tenant",target,403);
        var p=new Product("FF-01","甲商品","件",true,0);
        a.post("products",p);
        a.call("POST","products",p,409);
        String path="products/"+a.read("products").at("/items/0/id").asText();
        b.post("products",new Product("FF-01","乙商品","件",true,0));
        b.call("GET",path,null,404);
        b.call("PUT",path,p,404);
        assertEquals(1,b.read("products").get("total").asInt());
        var roles=b.read("roles");
        String audit=roles.at("/items/2/id").asText();
        var reader=new Member(email,new String[]{audit},true);
        b.call("PUT","members/"+b.read("members").at("/items/0/id").asText(),reader,409);
        b.call("POST","members",new Member(email,new String[]{a.read("roles").at("/items/0/id").asText()},true),404);
        b.post("members",reader);
        String old=a.context;
        a.post("me/active-tenant",target);
        assertEquals("乙商品",a.read("products").at("/items/0/name").asText());
        a.call("POST","products",p,403);
        a.call("GET","members",null,403);
        a.post("me/active-tenant",new Switch(first.get("tenantId").asText()));
        String fresh=a.context;
        a.context=old;
        a.call("POST","products",p,409);
        a.context=fresh;
        a.call("PUT",path,new Product("FF-01","甲商品","件",false,0),200);
        a.call("PUT",path,p,409);
        assertFalse(a.read(path).get("active").asBoolean());
    }
}
