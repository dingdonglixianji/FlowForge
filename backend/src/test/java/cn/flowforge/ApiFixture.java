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

abstract class ApiFixture {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;

    class Client {
        MockHttpSession session=new MockHttpSession();
        String context="";
        JsonNode call(String method,String path,Object body,int expected) throws Exception {
            var req=request(HttpMethod.valueOf(method),"/api/v1/"+path).session(session).header("X-Context",context);
            if(body!=null){
                var token=call("GET","csrf",null,200).get("token").asText();
                req.header("X-CSRF-TOKEN",token).contentType("application/json").content(json.writeValueAsBytes(body));
            }
            req.header("Idempotency-Key",UUID.randomUUID().toString());
            var result=mvc.perform(req).andReturn();
            if(expected==0)return json.valueToTree(result.getResponse().getStatus());
            assertEquals(expected,result.getResponse().getStatus(),path+" "+result.getResponse().getContentAsString());
            session=(MockHttpSession)result.getRequest().getSession(false);
            var data=json.readTree(result.getResponse().getContentAsByteArray());
            if(data.has("context"))context=data.get("context").asText();
            return data;
        }
        JsonNode read(String path)throws Exception{return call("GET",path,null,200);}
        JsonNode post(String path,Object body)throws Exception{return call("POST",path,body,200);}
    }

    record Signup(String company,String email,String password){}
    record Product(String sku,String name,String unit,boolean active,int version){}
    record Member(String email,String[] roleIds,boolean active){}
    record Switch(String tenantId){}

    String first(Client c,String path)throws Exception {
        return c.read(path).at("/items/0/id").asText();
    }
    String account(Client c)throws Exception{
        String email=UUID.randomUUID()+"@example.test";
        c.post("auth/register",new Signup("采购测试",email,"example123"));
        return email;
    }
    Map<String,Object> entry(String kind,boolean active){
        var row=new HashMap<String,Object>();
        row.put("name","材料中心");row.put("code","A001");row.put("active",active);row.put("version",0);
        if(kind!=null)row.put("kind",kind);
        return row;
    }
    String publish(Client admin,String lead,String finance,int threshold)throws Exception{
        var d=admin.post("workflows",Map.of("threshold",threshold,"low",List.of(lead),"high",List.of(lead,finance)));
        String path="workflows/"+d.get("id").asText()+"/publish";
        admin.post(path,Map.of());
        admin.call("POST",path,Map.of(),409);
        return path;
    }
    @Autowired org.springframework.jdbc.core.JdbcTemplate db;
}
