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
