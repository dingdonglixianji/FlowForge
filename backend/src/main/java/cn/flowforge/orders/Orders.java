package cn.flowforge.orders;

import cn.flowforge.identity.Access.Scope;
import jakarta.validation.constraints.*;
import java.util.*;
import java.math.BigDecimal;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import static org.springframework.http.HttpStatus.*;

@Service
@Transactional(propagation=Propagation.MANDATORY)
public class Orders {
    // All identifiers are constants, never supplied by an API caller.
    public enum Kind {
        PURCHASE("purchase","supplier","PO-","APPROVED","RECEIVED"),
        SALE("sales","customer","SO-","READY","SHIPPED");
        public final String table,partner,prefix,pending,posted;
        Kind(String table,String partner,String prefix,String pending,String posted){
            this.table=table;this.partner=partner;this.prefix=prefix;this.pending=pending;this.posted=posted;
        }
        public String sql(String template){
            return template.replace("{order}",table).replace("{partner}",partner);
        }
    }
    public record Line(@Positive long productId,@Positive int qty,
                       @NotNull @DecimalMin("0") @Digits(integer=16,fraction=2) BigDecimal unitPrice){
        BigDecimal subtotal(){return unitPrice.multiply(BigDecimal.valueOf(qty));}
    }
    public record Draft(long partner,long warehouse,String note,Integer version,List<Line> items){}
    private final JdbcTemplate db;
    public Orders(JdbcTemplate db){this.db=db;}

    private static final String HEADER="""
        select cast(o.id as char) id,o.order_no orderNo,o.{partner}_name {partner}Name,o.warehouse_name warehouseName,
        cast(o.{partner}_id as char) {partner}Id,cast(o.warehouse_id as char) warehouseId,
        o.status,o.version,o.note,o.cancel_reason cancelReason,cast(o.amount as char) amount,u.email applicant,
        (o.created_by=?) own,date_format(o.updated_at,'%Y-%m-%dT%H:%i:%sZ') updatedAt
        from {order}_orders o join memberships m on o.tenant_id=m.tenant_id and o.created_by=m.id
        join users u on u.id=m.user_id
        """;
    private static final String SCOPE="""
         where o.tenant_id=? and (? or (? and o.created_by=?) or (? and o.status=?) or (? and o.status=?))
        """;

    private List<Object> scope(Kind k,Scope a){
        var p=a.permissions();
        boolean all=p.contains(k.table+".all"),own=p.contains(k.table+".write");
        boolean post=p.contains("inventory.post"),posted=p.contains("inventory.read");
        if(!(all||own||post||posted))throw new ResponseStatusException(FORBIDDEN,"没有单据访问权限");
        return new ArrayList<>(List.of(a.tenant(),all,own,a.member(),post,k.pending,posted,k.posted));
    }

    public Optional<Long> pending(Kind k,Scope a){
        var p=a.permissions();
        if(!p.contains(k.table+".all")&&!p.contains(k.table+".write")&&!p.contains("inventory.post"))
            return Optional.empty();
        var args=scope(k,a);
        args.add(k.pending);
        return Optional.of(db.queryForObject(k.sql("select count(*) from {order}_orders o"+SCOPE+" and o.status=?"),
                Long.class,args.toArray()));
    }

    public Object list(Kind k,Scope a,String q,String status,int page,int size){
        if(page<1||size<1||size>100)throw new ResponseStatusException(BAD_REQUEST,"分页参数错误");
        String where=SCOPE+" and (locate(?,o.order_no)>0 or locate(?,o.{partner}_name)>0) and (?='' or o.status=?)";
        var args=scope(k,a);
        args.addAll(List.of(q,q,status,status));
        var total=db.queryForObject(k.sql("select count(*) from {order}_orders o"+where),Long.class,args.toArray());
        args.addFirst(a.member());args.add(size);args.add((page-1L)*size);
        return Map.of("items",db.queryForList(k.sql(HEADER+where+" order by o.id desc limit ? offset ?"),args.toArray()),"total",total);
    }

    public Map<String,Object> detail(Kind k,Scope a,long id){
        var args=scope(k,a);
        args.addFirst(a.member());args.add(id);
        var rows=db.queryForList(k.sql(HEADER+SCOPE+" and o.id=?"),args.toArray());
        if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"单据不存在");
        var result=rows.getFirst();
        result.put("items",db.queryForList(k.sql("""
            select cast(product_id as char) productId,sku,name,unit,qty,cast(unit_price as char) unitPrice,
            cast(subtotal as char) subtotal from {order}_items where tenant_id=? and order_id=? order by id
            """),a.tenant(),id));
        return result;
    }

    private static final BigDecimal LIMIT=new BigDecimal("10000000000000000");
    public Object save(Kind k,Scope a,Long id,Draft d){
        long t=a.tenant(),m=a.member();
        if(id!=null){
            var rows=db.queryForList(k.sql("""
                select status,version from {order}_orders where tenant_id=? and id=? and created_by=? for update
                """),t,id,m);
            if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,"本人单据不存在");
            if(d.version==null)throw new ResponseStatusException(BAD_REQUEST,"缺少版本号");
            if(!"DRAFT".equals(rows.getFirst().get("status"))||!d.version.equals(rows.getFirst().get("version")))
                throw new ResponseStatusException(CONFLICT,"单据已变更，请刷新后重试");
        }
        var partner=active(k.sql("select name,active from partners where kind=upper('{partner}') and tenant_id=? and id=?"),
                t,d.partner,k==Kind.PURCHASE?"供应商":"客户");
        var warehouse=active("select name,active from warehouses where tenant_id=? and id=?",t,d.warehouse,"仓库");
        var goods=new HashMap<Long,Map<String,Object>>();
        BigDecimal amount=BigDecimal.ZERO;
        for(Line line:d.items.stream().sorted(Comparator.comparingLong(Line::productId)).toList()){
            if(goods.containsKey(line.productId))throw new ResponseStatusException(BAD_REQUEST,"同一商品不可重复");
            goods.put(line.productId,active("select sku,name,unit,active from products where tenant_id=? and id=?",t,line.productId,"商品"));
            amount=amount.add(line.subtotal());
            if(amount.compareTo(LIMIT)>=0)throw new ResponseStatusException(BAD_REQUEST,"总金额超出允许范围");
        }
        String note=Objects.toString(d.note,"").strip();
        if(id==null){
            String number=k.prefix+UUID.randomUUID().toString().replace("-","").substring(0,16).toUpperCase(Locale.ROOT);
            db.update(k.sql("""
                insert into {order}_orders(tenant_id,order_no,{partner}_id,warehouse_id,{partner}_name,warehouse_name,
                amount,note,created_by,updated_by) values(?,?,?,?,?,?,?,?,?,?)
                """),t,number,d.partner,d.warehouse,partner.get("name"),warehouse.get("name"),amount,note,m,m);
            id=db.queryForObject("select last_insert_id()",Long.class);
        }else{
            db.update(k.sql("""
                update {order}_orders set {partner}_id=?,warehouse_id=?,{partner}_name=?,warehouse_name=?,
                amount=?,note=?,updated_by=?,version=version+1 where tenant_id=? and id=? and created_by=?
                """),d.partner,d.warehouse,partner.get("name"),warehouse.get("name"),amount,note,m,t,id,m);
            db.update(k.sql("delete from {order}_items where tenant_id=? and order_id=?"),t,id);
        }
        for(Line line:d.items){
            var p=goods.get(line.productId);
            db.update(k.sql("""
                insert into {order}_items(tenant_id,order_id,product_id,sku,name,unit,qty,unit_price,subtotal)
                values(?,?,?,?,?,?,?,?,?)
                """),t,id,line.productId,p.get("sku"),p.get("name"),p.get("unit"),line.qty,line.unitPrice,line.subtotal());
        }
        return detail(k,a,id);
    }
    private Map<String,Object> active(String sql,long t,long id,String label){
        var rows=db.queryForList(sql+" for share",t,id);
        if(rows.isEmpty())throw new ResponseStatusException(NOT_FOUND,label+"不存在");
        if(!Boolean.TRUE.equals(rows.getFirst().get("active")))throw new ResponseStatusException(CONFLICT,label+"已停用，请重新选择");
        return rows.getFirst();
    }
}
