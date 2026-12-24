package cn.flowforge.inventory;

import cn.flowforge.identity.Access;
import cn.flowforge.identity.Access.*;
import cn.flowforge.orders.Idempotency;
import cn.flowforge.orders.Orders.Kind;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@RestController
@RequestMapping("/api/v1")
@Transactional(isolation=Isolation.READ_COMMITTED)
public class Posting {
    public record Command(@NotNull @PositiveOrZero Integer version,@Size(max=300) String reason){}
    private record Header(long warehouse,String status,int version,long owner,String number){}
    private record Item(long id,long product,long qty,String sku){}
    private final Access access;
    private final JdbcTemplate db;
    private final Idempotency keys;
    public Posting(Access access,JdbcTemplate db,Idempotency keys){this.access=access;this.db=db;this.keys=keys;}

    @PostMapping("/purchases/{id}/{action:receive|cancel}")
    public Object purchase(@AuthenticationPrincipal Session s,@PathVariable long id,@PathVariable String action,
              @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Command cmd){
        return execute(s,Kind.PURCHASE,id,action,key,cmd);
    }
    @PostMapping("/sales/{id}/{action:submit|ship|cancel}")
    public Object sale(@AuthenticationPrincipal Session s,@PathVariable long id,@PathVariable String action,
              @RequestHeader(value="Idempotency-Key",required=false) String key,@Valid @RequestBody Command cmd){
        return execute(s,Kind.SALE,id,action,key,cmd);
    }
    private Object execute(Session s,Kind k,long id,String action,String key,Command cmd){
        boolean stock=action.equals("receive")||action.equals("ship");
        db.queryForObject("select id from tenants where id=? for share",Long.class,s.tenant());
        var a=access.require(s,stock?"inventory.post":k.table+".write");
        return keys.run(a,k.table+"."+action,key,id,cmd,()->{
            var orders=db.query(k.sql("""
                select warehouse_id,status,version,created_by,order_no from {order}_orders
                where tenant_id=? and id=? for update
                """),(r,n)->new Header(r.getLong(1),r.getString(2),r.getInt(3),r.getLong(4),r.getString(5)),a.tenant(),id);
            if(orders.isEmpty()||(!stock&&orders.getFirst().owner!=a.member()))
                throw new ResponseStatusException(NOT_FOUND,"单据不存在");
            Header h=orders.getFirst();
            if(h.version!=cmd.version)throw conflict();
            String target,reason=null;
            if(stock){
                if(!k.pending.equals(h.status))throw conflict();
                post(a,k,id,h.warehouse);
                target=k.posted;
            }else if(action.equals("submit")){
                if(!"DRAFT".equals(h.status))throw conflict();
                checkActive(a.tenant(),id);
                target="READY";
            }else{
                if(!k.pending.equals(h.status)&&!(k==Kind.SALE&&"DRAFT".equals(h.status)))throw conflict();
                reason=Objects.toString(cmd.reason,"").strip();
                if(k==Kind.PURCHASE&&reason.isBlank())throw new ResponseStatusException(BAD_REQUEST,"取消采购单须填写原因");
                target="CANCELLED";
            }
            if(db.update(k.sql("""
                update {order}_orders set status=?,version=version+1,updated_by=?,cancel_reason=?
                where tenant_id=? and id=? and version=? and status=?
                """),target,a.member(),reason,a.tenant(),id,h.version,h.status)!=1)throw conflict();
            db.update("""
                insert into audit_logs(tenant_id,actor,action,resource,trace_id) values(?,?,?,?,?)
                """,a.tenant(),a.member(),action.toUpperCase(Locale.ROOT),k.table+"/"+id,UUID.randomUUID().toString());
            if(stock) db.update("insert into notifications(tenant_id,recipient,message) values(?,?,?)",
                a.tenant(),h.owner,h.number+(k==Kind.PURCHASE?" 已收货":" 已出库"));
            return Map.of("id",Long.toString(id),"orderNo",h.number,"status",target,"version",h.version+1);
        });
    }
    private ResponseStatusException conflict(){
        return new ResponseStatusException(CONFLICT,"单据状态或版本已变化，请刷新后重试");
    }
    private void checkActive(long tenant,long id){
        var rows=db.queryForList("""
            select p.active and c.active and w.active from sales_orders o
            join sales_items i on i.tenant_id=o.tenant_id and i.order_id=o.id
            join products p on p.tenant_id=i.tenant_id and p.id=i.product_id
            join partners c on c.tenant_id=o.tenant_id and c.id=o.customer_id and c.kind='CUSTOMER'
            join warehouses w on w.tenant_id=o.tenant_id and w.id=o.warehouse_id
            where o.tenant_id=? and o.id=? for share
            """,Integer.class,tenant,id);
        if(rows.isEmpty()||rows.contains(0))throw new ResponseStatusException(CONFLICT,"请更换停用的客户、商品或仓库");
    }

    private void post(Scope a,Kind k,long id,long warehouse){
        long t=a.tenant();
        var items=db.query(k.sql("""
            select id,product_id,qty,sku from {order}_items where tenant_id=? and order_id=? order by product_id
            """),(r,n)->new Item(r.getLong(1),r.getLong(2),r.getLong(3),r.getString(4)),t,id);
        if(items.isEmpty())throw conflict();
        boolean inbound=k==Kind.PURCHASE;
        for(Item i:items){
            if(inbound){
                db.update("""
                    insert into stock_balances(tenant_id,warehouse_id,product_id,qty) values(?,?,?,?)
                    on duplicate key update qty=qty+?
                    """,t,warehouse,i.product,i.qty,i.qty);
            }else if(db.update("""
                update stock_balances set qty=qty-?
                where tenant_id=? and warehouse_id=? and product_id=? and qty>=?
                """,i.qty,t,warehouse,i.product,i.qty)==0){
                throw new ResponseStatusException(CONFLICT,"商品 "+i.sku+" 库存不足，整单未出库");
            }
            // The balance row is exclusively locked until the document transaction commits.
            db.update("""
                insert into stock_movements(tenant_id,warehouse_id,product_id,delta,balance_after,purchase_item_id,sales_item_id,actor)
                select tenant_id,warehouse_id,product_id,?,qty,?,?,? from stock_balances
                where tenant_id=? and warehouse_id=? and product_id=?
                """,inbound?i.qty:-i.qty,inbound?i.id:null,inbound?null:i.id,a.member(),t,warehouse,i.product);
        }
    }
}
