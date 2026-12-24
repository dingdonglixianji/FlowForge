package cn.flowforge;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class InventoryTest extends ApiFixture {
    final Client admin=new Client(),store=new Client(),lead=new Client(),seller=new Client();
    String tenant,warehouse,customer,supplier,p1,p2,csrf;
    Map<String,Integer> v(int n){return Map.of("version",n);}
    Map<String,Object> line(String id,int qty){return Map.of("productId",id,"qty",qty,"unitPrice","1.00");}
    Map<String,Object> draft(boolean sale,List<?> items){
        return Map.of("warehouseId",warehouse,sale?"customerId":"supplierId",sale?customer:supplier,"items",items);
    }
    void join(Client c,String role)throws Exception{
        admin.post("members",new Member(account(c),new String[]{role},true));
        c.post("me/active-tenant",new Switch(tenant));
    }
    void setup()throws Exception{
        account(admin);
        tenant=admin.read("me").get("tenantId").asText();
        var roles=admin.read("roles").get("items");
        String leadId=roles.get(5).get("id").asText();
        join(lead,leadId);join(store,roles.get(1).get("id").asText());join(seller,roles.get(4).get("id").asText());
        publish(admin,leadId,roles.get(6).get("id").asText(),10000);
        admin.post("warehouses",entry(null,true));admin.post("partners",entry("CUSTOMER",true));
        admin.post("partners",entry("SUPPLIER",true));
        warehouse=first(admin,"warehouses");customer=first(admin,"partners?kind=CUSTOMER");supplier=first(admin,"partners?kind=SUPPLIER");
        admin.post("products",new Product("A","轴承","件",true,0));p1=first(admin,"products");
        admin.post("products",new Product("B","线材","件",true,0));p2=first(admin,"products");
        csrf=store.read("csrf").get("token").asText();
    }
    String approved(List<?> items)throws Exception{
        String path="purchases/"+admin.post("purchases",draft(false,items)).get("id").asText();
        store.call("POST",path+"/receive",v(0),409);
        admin.post(path+"/submit",v(0));
        lead.post("tasks/"+lead.read("tasks").at("/items/0/taskId").asText()+"/decision",Map.of("decision","APPROVE"));
        return path;
    }
    String ready(List<?> items)throws Exception{
        String path="sales/"+seller.post("sales",draft(true,items)).get("id").asText();
        seller.post(path+"/submit",v(0));
        return path;
    }
    MockHttpServletResponse send(String path,String key,int version)throws Exception{
        return mvc.perform(post("/api/v1/"+path).session(store.session).header("X-Context",store.context)
            .header("X-CSRF-TOKEN",csrf).header("Idempotency-Key",key)
            .contentType("application/json").content(json.writeValueAsBytes(v(version)))).andReturn().getResponse();
    }
    interface Request {MockHttpServletResponse run(int i)throws Exception;}
    List<MockHttpServletResponse> race(int n,Request request)throws Exception{
        try(var pool=Executors.newFixedThreadPool(n)){
            var start=new CyclicBarrier(n);
            var futures=IntStream.range(0,n).mapToObj(i->pool.submit(()->{
                start.await(10,TimeUnit.SECONDS);return request.run(i);
            })).toList();
            var results=new ArrayList<MockHttpServletResponse>();
            for(var future:futures)results.add(future.get(30,TimeUnit.SECONDS));
            return results;
        }
    }
    int qty()throws Exception{
        return store.read("inventory/balances?warehouseId="+warehouse+"&productId="+p1).at("/items/0/qty").asInt(-1);
    }
    int count(String sql){return db.queryForObject(sql,Integer.class,tenant);}
    @Test void dashboardShanghaiDays()throws Exception{
        setup();
        String path=approved(List.of(line(p1,10)));
        assertEquals(1,store.read("dashboard").get("receive").asInt());
        store.post(path+"/receive",v(2));
        // Shanghai midnight six days ago, expressed in the JDBC session's UTC.
        db.update("""
            update stock_movements set created_at=date(utc_timestamp()+interval 8 hour)-interval 6 day-interval 8 hour
            where tenant_id=?
            """,tenant);
        assertEquals(10,store.read("dashboard").at("/days/0/inbound").asInt());
        db.update("update stock_movements set created_at=created_at-interval 1 microsecond where tenant_id=?",tenant);
        var summary=store.read("dashboard");
        assertEquals(0,summary.get("receive").asInt());
        for(var day:summary.get("days"))assertEquals(0,day.get("inbound").asInt());
        assertEquals(10,qty());
    }
    @Test void concurrentPosting()throws Exception{
        setup();
        String path=approved(List.of(line(p1,10)));
        String receive=path+"/receive";
        admin.call("POST",receive,v(2),403);
        seller.call("GET","inventory/balances",null,403);
        assertEquals(0,store.read("inventory/balances").get("total").asInt());
        assertEquals(400,send(receive,"",2).getStatus());
        var replay=race(10,i->send(receive,"receive-1",2));
        String result=replay.getFirst().getContentAsString();
        for(var response:replay){
            assertEquals(200,response.getStatus(),response.getContentAsString());
            assertEquals(result,response.getContentAsString());
        }
        assertEquals(409,send(receive,"receive-1",3).getStatus());
        assertEquals(409,send(receive,"another",2).getStatus());
        assertEquals(10,qty());
        assertEquals(1,count("select count(*) from stock_movements where tenant_id=?"));
        System.out.println("M4 receive: 10 responses, 1 movement, qty=10");
        var orders=new ArrayList<String>();
        for(int i=0;i<20;i++)orders.add(ready(List.of(line(p1,1))));
        assertEquals(10,qty());
        seller.call("POST",orders.getFirst()+"/ship",v(1),403);
        var responses=race(20,i->send(orders.get(i)+"/ship","out-"+i,1));
        int ok=0;
        for(int i=0;i<20;i++){
            var r=responses.get(i);
            if(r.getStatus()==200){
                ok++;
                assertEquals(r.getContentAsString(),send(orders.get(i)+"/ship","out-"+i,1).getContentAsString());
            }else{
                assertEquals(409,r.getStatus());
                assertTrue(json.readTree(r.getContentAsByteArray()).get("message").asText().contains("库存不足"));
            }
        }
        assertEquals(10,ok);assertEquals(0,qty());
        assertEquals(10,count("select count(*) from sales_orders where tenant_id=? and status='SHIPPED'"));
        assertEquals(10,count("select count(*) from sales_orders where tenant_id=? and status='READY'"));
        assertEquals(10,count("select count(*) from audit_logs where tenant_id=? and action='SHIP'"));
        assertEquals(10,count("select count(*) from idempotency_records where tenant_id=? and operation='sales.ship'"));
        assertEquals(0,count("select sum(delta) from stock_movements where tenant_id=?"));
        var moves=store.read("inventory/movements?warehouseId="+warehouse+"&productId="+p1);
        assertEquals(11,moves.get("total").asInt());
        for(int i=0;i<=10;i++)assertEquals(i,moves.at("/items/"+i+"/balanceAfter").asInt());
        System.out.println("M4 ship: 20 requests, 10 shipped, 10 insufficient, qty=0, 10 outgoing movements");
    }
    @Test void rollbackAndIsolation()throws Exception{
        setup();
        var other=new Client();account(other);
        var guard=new Client();
        other.post("members",new Member(account(guard),new String[]{other.read("roles").at("/items/1/id").asText()},true));
        guard.post("me/active-tenant",new Switch(other.read("me").get("tenantId").asText()));
        String po=approved(List.of(line(p1,5)));
        guard.call("POST",po+"/receive",v(2),404);
        store.post(po+"/receive",v(2));
        String sale=ready(List.of(line(p2,1),line(p1,3)));
        guard.call("GET",sale,null,404);guard.call("POST",sale+"/ship",v(1),404);
        assertEquals(0,guard.read("inventory/movements").get("total").asInt());
        assertEquals(0,guard.read("inventory/balances?productId="+p1).get("total").asInt());
        assertEquals(409,send(sale+"/ship","retry",1).getStatus());
        assertEquals(5,qty());
        assertEquals(1,count("select count(*) from stock_movements where tenant_id=?"));
        assertEquals(0,count("select count(*) from audit_logs where tenant_id=? and action='SHIP'"));
        assertEquals(0,count("select count(*) from idempotency_records where tenant_id=? and operation='sales.ship'"));
        assertEquals("READY",seller.read(sale).get("status").asText());
        String restock=approved(List.of(line(p2,1)));
        store.post(restock+"/receive",v(2));
        assertEquals(200,send(sale+"/ship","retry",1).getStatus());
        assertEquals(2,qty());
        assertEquals(4,count("select count(*) from stock_movements where tenant_id=?"));
        seller.call("POST",sale+"/cancel",v(2),409);
        var patch=new HashMap<>(draft(true,List.of(line(p1,1))));
        patch.put("version",2);
        seller.call("PATCH",sale,patch,409);
        String cancelled=ready(List.of(line(p1,1)));
        seller.post(cancelled+"/cancel",v(1));
        store.call("POST",cancelled+"/ship",v(2),409);
        String cancelledPo=approved(List.of(line(p1,1)));
        admin.call("POST",cancelledPo+"/cancel",v(2),400);
        admin.post(cancelledPo+"/cancel",Map.of("version",2,"reason","采购计划调整"));
        store.call("POST",cancelledPo+"/receive",v(3),409);
        assertEquals(2,qty());
        System.out.println("M4 rollback: first qty=5, no partial movement, READY, retry after restock qty=2");
    }
    @Test void saleOwnershipAndStates()throws Exception{
        setup();
        var body=new HashMap<>(draft(true,List.of(line(p1,2))));
        body.put("customerId",supplier);
        seller.call("POST","sales",body,404);
        body.put("customerId",customer);
        var path="sales/"+seller.post("sales",body).get("id").asText();
        store.call("GET",path,null,404);
        assertEquals(0,store.read("sales").get("total").asInt());
        body.put("version",0);
        body.put("items",List.of(line(p2,3)));
        admin.call("PATCH",path,body,404);
        assertEquals("3.00",seller.call("PATCH",path,body,200).get("amount").asText());
        seller.call("PATCH",path,body,409);
        seller.call("POST",path+"/submit",v(0),409);
        admin.call("PUT","products/"+p2,new Product("B","线材","件",false,0),200);
        seller.call("POST",path+"/submit",v(1),409);
        seller.post(path+"/cancel",v(1));
        assertEquals("CANCELLED",seller.read(path).get("status").asText());
        seller.call("POST",path+"/submit",v(2),409);
        assertEquals(0,count("select count(*) from stock_movements where tenant_id=?"));
    }
}
