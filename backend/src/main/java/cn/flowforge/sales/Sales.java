package cn.flowforge.sales;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import cn.flowforge.orders.*;
import cn.flowforge.orders.Orders.Line;
import static cn.flowforge.orders.Orders.Kind.SALE;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/sales")
@Transactional
public class Sales {
    public record Input(@Positive long customerId,@Positive long warehouseId,@Size(max=300) String note,
                        @PositiveOrZero Integer version,@NotEmpty @Size(max=100) List<@Valid @NotNull Line> items){
        Orders.Draft draft(){return new Orders.Draft(customerId,warehouseId,note,version,items);}
    }
    private final Orders orders;
    private final Access access;
    private final Idempotency keys;
    public Sales(Orders orders,Access access,Idempotency keys){
        this.orders=orders;this.access=access;this.keys=keys;
    }

    @GetMapping
    public Object list(@AuthenticationPrincipal Session s,@RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="") String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){
        return orders.list(SALE,access.require(s,"product.read"),q,status,page,size);
    }
    @GetMapping("/{id}")
    public Object detail(@AuthenticationPrincipal Session s,@PathVariable long id){
        return orders.detail(SALE,access.require(s,"product.read"),id);
    }
    @PostMapping
    public Object create(@AuthenticationPrincipal Session s,@Valid @RequestBody Input d,
                         @RequestHeader(value="Idempotency-Key",required=false) String key){
        var a=access.require(s,"sales.write");
        return keys.run(a,"sales.create",key,0,d,()->orders.save(SALE,a,null,d.draft()));
    }
    @PatchMapping("/{id}")
    public Object edit(@AuthenticationPrincipal Session s,@PathVariable long id,@Valid @RequestBody Input d,
                       @RequestHeader(value="Idempotency-Key",required=false) String key){
        var a=access.require(s,"sales.write");
        return keys.run(a,"sales.edit",key,id,d,()->orders.save(SALE,a,id,d.draft()));
    }
}
