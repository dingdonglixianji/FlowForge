package cn.flowforge.catalog;

import org.apache.ibatis.annotations.*;
import java.util.*;

@Mapper
interface ProductMapper {
    String FIELDS="select cast(id as char) id,sku,name,unit,active,version from products ";
    String FILTER="where tenant_id=#{tenant} and (locate(#{q},sku)>0 or locate(#{q},name)>0) and (#{active} is null or active=#{active})";

    @Select(FIELDS+FILTER+" order by id desc limit #{size} offset #{offset}")
    List<Map<String,Object>> list(long tenant,String q,Boolean active,int size,long offset);

    @Select("select count(*) from products "+FILTER)
    long count(long tenant,String q,Boolean active);

    @Select(FIELDS+"where tenant_id=#{tenant} and id=#{id}")
    Map<String,Object> find(long tenant,long id);

    @Insert("""
        insert into products(tenant_id,sku,name,unit,active,created_by,updated_by)
        values(#{tenant},#{p.sku},#{p.name},#{p.unit},#{p.active},#{member},#{member})
        """)
    void insert(long tenant,long member,Products.Input p);

    @Update("""
        update products set sku=#{p.sku},name=#{p.name},unit=#{p.unit},active=#{p.active},
        updated_by=#{member},version=version+1 where tenant_id=#{tenant} and id=#{id} and version=#{p.version}
        """)
    int edit(long tenant,long member,long id,Products.Input p);
}
