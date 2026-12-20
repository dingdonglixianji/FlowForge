package cn.flowforge.procurement;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import cn.flowforge.orders.*;
import cn.flowforge.orders.Orders.Line;
import static cn.flowforge.orders.Orders.Kind.PURCHASE;
import java.util.List;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/purchases")
@Transactional
public class Purchases {
    public record Input(@Positive long supplierId,@Positive long warehouseId,@Size(max=300) String note,
                        @PositiveOrZero Integer version,@NotEmpty @Size(max=100) List<@Valid @NotNull Line> items){
        Orders.Draft draft(){return new Orders.Draft(supplierId,warehouseId,note,version,items);}
    }
    private final Orders orders;
    private final Access access;

    public Purchases(Orders orders,Access access){
        this.orders=orders;this.access=access;
    }

    @GetMapping
    public Object list(@AuthenticationPrincipal Session s,@RequestParam(defaultValue="") String q,
            @RequestParam(defaultValue="") String status,@RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){
        return orders.list(PURCHASE,access.require(s,"product.read"),q,status,page,size);
    }
    @GetMapping("/{id}")
    public Object detail(@AuthenticationPrincipal Session s,@PathVariable long id){
        return orders.detail(PURCHASE,access.require(s,"product.read"),id);
    }
    @PostMapping
    public Object create(@AuthenticationPrincipal Session s,@Valid @RequestBody Input d){
        var a=access.require(s,"purchase.write");
        return orders.save(PURCHASE,a,null,d.draft());
    }
    @PatchMapping("/{id}")
    public Object edit(@AuthenticationPrincipal Session s,@PathVariable long id,@Valid @RequestBody Input d){
        var a=access.require(s,"purchase.write");
        return orders.save(PURCHASE,a,id,d.draft());
    }
}
