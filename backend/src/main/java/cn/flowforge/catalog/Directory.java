package cn.flowforge.catalog;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/{resource:warehouses|partners}")
class Directory {
    enum Kind { SUPPLIER, CUSTOMER }
    record Entry(@NotBlank @Size(max=48) String code,@NotBlank @Size(max=100) String name,
                 @Size(max=200) String address,@Size(max=48) String contact,@Size(max=32) String phone,
                 @NotNull Boolean active,@PositiveOrZero Integer version,Kind kind) {}
    private final Access access;
    private final JdbcTemplate db;
    Directory(Access access,JdbcTemplate db){this.access=access;this.db=db;}

    // SQL identifiers and kind predicates come exclusively from this whitelist.
    private record Source(String table,String permission,Kind kind) {
        String condition(){return " where tenant_id=?"+(kind==null?"":" and kind='"+kind.name()+"'");}
        String select(){return "select cast(id as char) id,code,name,address,contact,phone,active,version"+
            (kind==null?"":",kind")+" from "+table+condition();}
    }

    private Source source(String resource,Kind kind){
        if(resource.equals("warehouses") && kind==null)return new Source("warehouses","warehouse",null);
        if(resource.equals("partners") && kind!=null)return new Source("partners",kind.name().toLowerCase(Locale.ROOT),kind);
        throw new ResponseStatusException(BAD_REQUEST,"请指定正确的资料类型");
    }

    @GetMapping({"","/{id}"})
    Object read(@AuthenticationPrincipal Session s,@PathVariable String resource,@PathVariable(required=false) Long id,
            @RequestParam(required=false) Kind kind,@RequestParam(defaultValue="") String q,
            @RequestParam(required=false) Boolean active,@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size){
        Source src=source(resource,kind);
        long t=access.require(s,src.permission+".read").tenant();
        if(id!=null){
            var rows=db.queryForList(src.select()+" and id=?",t,id);
            if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"资料不存在");
            return rows.getFirst();
        }
        if(page<1||size<1||size>100)throw new ResponseStatusException(BAD_REQUEST,"分页参数错误");
        String filter=" and (locate(?,name)>0 or locate(?,code)>0) and (? is null or active=?)";
        return Map.of("items",db.queryForList(src.select()+filter+" order by id desc limit ? offset ?",t,q,q,active,active,size,(page-1L)*size),
            "total",db.queryForObject("select count(*) from "+src.table+src.condition()+filter,Long.class,t,q,q,active,active));
    }

    @PostMapping
    @Transactional
    public void add(@AuthenticationPrincipal Session s,@PathVariable String resource,@Valid @RequestBody Entry e){
        Source src=source(resource,e.kind);
        var a=access.require(s,src.permission+".write");
        db.update("insert into "+src.table+"(tenant_id,code,name,address,contact,phone,active,created_by,updated_by"+
            (e.kind==null?") values(?,?,?,?,?,?,?,?,?)":",kind) values(?,?,?,?,?,?,?,?,?,'"+e.kind.name()+"')"),
            a.tenant(),e.code.strip(),e.name.strip(),clean(e.address),clean(e.contact),clean(e.phone),e.active,a.member(),a.member());
    }

    @PutMapping("/{id}")
    @Transactional
    public void edit(@AuthenticationPrincipal Session s,@PathVariable String resource,@PathVariable long id,@Valid @RequestBody Entry e){
        Source src=source(resource,e.kind);
        var a=access.require(s,src.permission+".write");
        if(e.version==null)throw new ResponseStatusException(BAD_REQUEST,"缺少版本号");
        int changed=db.update("update "+src.table+" set code=?,name=?,address=?,contact=?,phone=?,active=?,updated_by=?,version=version+1"+
            src.condition()+" and id=? and version=?",e.code.strip(),e.name.strip(),clean(e.address),clean(e.contact),clean(e.phone),
            e.active,a.member(),a.tenant(),id,e.version);
        if(changed==0){
            if(db.queryForList(src.select()+" and id=?",a.tenant(),id).isEmpty())
                throw new ResponseStatusException(NOT_FOUND,"资料不存在");
            throw new ResponseStatusException(CONFLICT,"资料已被修改，请刷新后重试");
        }
    }
    private String clean(String value){return value==null?"":value.strip();}
}
