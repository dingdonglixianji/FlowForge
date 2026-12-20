package cn.flowforge.catalog;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.annotation.Transactional;
import static org.springframework.http.HttpStatus.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/products")
class Products {
    private final Access access;
    private final ProductMapper mapper;
    Products(Access access,ProductMapper mapper){this.access=access;this.mapper=mapper;}

    public record Input(@NotBlank @Size(max=48) String sku,@NotBlank @Size(max=100) String name,
                 @NotBlank @Size(max=12) String unit,@NotNull Boolean active,@PositiveOrZero Integer version){
        public Input {
            if(sku!=null)sku=sku.strip();
            if(name!=null)name=name.strip();
            if(unit!=null)unit=unit.strip();
        }
    }

    @GetMapping
    @Transactional(readOnly=true)
    public Object list(@AuthenticationPrincipal Session s,@RequestParam(defaultValue="") String q,
            @RequestParam(required=false) Boolean active,@RequestParam(defaultValue="1") int page,
            @RequestParam(defaultValue="20") int size){
        if(page<1||size<1||size>100)throw new ResponseStatusException(BAD_REQUEST,"分页参数错误");
        long t=access.require(s,"product.read").tenant();
        return Map.of("items",mapper.list(t,q,active,size,(page-1L)*size),"total",mapper.count(t,q,active));
    }

    @GetMapping("/{id}")
    Object detail(@AuthenticationPrincipal Session s,@PathVariable long id){
        var product=mapper.find(access.require(s,"product.read").tenant(),id);
        if(product==null)throw new ResponseStatusException(NOT_FOUND,"商品不存在");
        return product;
    }

    @PostMapping
    @Transactional
    public void create(@AuthenticationPrincipal Session s,@Valid @RequestBody Input p){
        var scope=access.require(s,"product.write");
        mapper.insert(scope.tenant(),scope.member(),p);
    }

    @PutMapping("/{id}")
    @Transactional
    public void update(@AuthenticationPrincipal Session s,@PathVariable long id,@Valid @RequestBody Input p){
        var scope=access.require(s,"product.write");
        if(p.version==null)throw new ResponseStatusException(BAD_REQUEST,"缺少版本号");
        if(mapper.edit(scope.tenant(),scope.member(),id,p)==0){
            if(mapper.find(scope.tenant(),id)==null)throw new ResponseStatusException(NOT_FOUND,"商品不存在");
            throw new ResponseStatusException(CONFLICT,"商品已变更，请刷新后重试");
        }
    }
}
