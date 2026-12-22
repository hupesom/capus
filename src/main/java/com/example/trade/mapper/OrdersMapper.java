package com.example.trade.mapper;

import com.example.trade.entity.Orders;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * @author maofan
 * @create 2026-10-26 14:09
 */
@Mapper
public interface OrdersMapper {

    /** status 固定 1（待确认），价格/买卖双方由服务端填 */
    @Insert("insert into orders (order_no,buyer_id,seller_id,goods_id,price,status) " +
            "values (#{orderNo},#{buyerId},#{sellerId},#{goodsId},#{price},1)")
    void add(Orders orders);

    /** role 分支必中一条，传非法值走 seller，不会返回全部订单 */
    List<Orders> mine(@Param("role") String role, @Param("id") Integer id);

    @Select("select * from orders where id = #{id}")
    Orders detail(@Param("id") Long id);

    /** 只有待确认(1)的订单能改，且必须是买方或卖方本人 */
    @Update("update orders set status=#{status},update_time=now() " +
            "where id=#{id} and status=1 and (buyer_id=#{userId} or seller_id=#{userId})")
    int confirm(@Param("status") Integer status, @Param("id") Long id, @Param("userId") Integer userId);
    @Select("select count(*) from  orders where goods_id =#{goodsId}")
    int countByGoodsId(@Param("goodsId") Long goodsId);
}
