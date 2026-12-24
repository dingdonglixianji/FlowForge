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
