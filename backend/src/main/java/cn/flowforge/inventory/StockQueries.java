package cn.flowforge.inventory;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.Session;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1/inventory")
public class StockQueries {
    private final JdbcTemplate db;
    private final Access access;
    public StockQueries(JdbcTemplate db,Access access){this.db=db;this.access=access;}

    private static final String FIELDS="""
        select cast(b.warehouse_id as char) warehouseId,cast(b.product_id as char) productId,
        w.name warehouseName,w.code warehouseCode,p.sku,p.name,p.unit,
        """;
    private static final String BALANCES="""
        b.qty,date_format(b.updated_at,'%Y-%m-%dT%H:%i:%sZ') updatedAt from stock_balances b
        """;
    private static final String MOVEMENTS="""
        cast(b.id as char) id,b.delta,b.balance_after balanceAfter,u.email actor,
        if(b.purchase_item_id is null,'sales','purchases') source,
        cast(coalesce(po.id,so.id) as char) orderId,coalesce(po.order_no,so.order_no) orderNo,
        date_format(b.created_at,'%Y-%m-%dT%H:%i:%sZ') createdAt
        from stock_movements b
        join memberships m on m.tenant_id=b.tenant_id and m.id=b.actor
        join users u on u.id=m.user_id
        left join purchase_items pi on pi.tenant_id=b.tenant_id and pi.id=b.purchase_item_id
        left join purchase_orders po on po.tenant_id=pi.tenant_id and po.id=pi.order_id
        left join sales_items si on si.tenant_id=b.tenant_id and si.id=b.sales_item_id
        left join sales_orders so on so.tenant_id=si.tenant_id and so.id=si.order_id
        """;
    private static final String FILTER="""
        join warehouses w on w.tenant_id=b.tenant_id and w.id=b.warehouse_id
        join products p on p.tenant_id=b.tenant_id and p.id=b.product_id
        where b.tenant_id=? and (? is null or b.warehouse_id=?) and (? is null or b.product_id=?)
        and (locate(?,p.sku)>0 or locate(?,p.name)>0) and (locate(?,w.code)>0 or locate(?,w.name)>0)
        """;
    @GetMapping("/{view:balances|movements}")
    @Transactional(readOnly=true)
    public Object query(@AuthenticationPrincipal Session s,@PathVariable String view,
        @RequestParam(required=false) Long warehouseId,@RequestParam(required=false) Long productId,
        @RequestParam(defaultValue="") String q,@RequestParam(defaultValue="") String warehouse,
        @RequestParam(defaultValue="1") int page,@RequestParam(defaultValue="20") int size){
        long t=access.require(s,"inventory.read").tenant();
        if(page<1||size<1||size>100)throw new ResponseStatusException(BAD_REQUEST,"分页参数错误");
        boolean movements=view.equals("movements");
        var args=new ArrayList<Object>(Arrays.asList(t,warehouseId,warehouseId,productId,productId,q,q,warehouse,warehouse));
        var count=db.queryForObject("select count(*) from "+(movements?"stock_movements":"stock_balances")+" b "+
            FILTER,Long.class,args.toArray());
        args.add(size);args.add((page-1L)*size);
        String sort=movements?" order by b.id desc":" order by b.warehouse_id,b.product_id";
        return Map.of("items",db.queryForList(FIELDS+(movements?MOVEMENTS:BALANCES)+FILTER+sort+" limit ? offset ?",args.toArray()),
            "total",count);
    }
}
