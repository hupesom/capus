package com.example.trade.mapper;

import com.example.trade.entity.Goods;
import org.apache.ibatis.annotations.*;

import java.util.List;
import java.util.Map;

/**
 * @author maofan
 * @create 2026-10-26 10:14
 */
@Mapper
public interface GoodsMapper {

    /**
     * status 固定 1、view_count 固定 0，seller_id / create_user 由服务端赋值。
     * useGeneratedKeys 回填自增 id：发布后要拿 id 去写 Redis GEO。
     * 面交点坐标由服务端按 pickup_spot 字典换算好后写入，可空。
     */
    @Insert("insert into goods(title,description,price,original_price,cover_img,pickup_spot,longitude,latitude," +
            "category_id,seller_id,status,view_count,create_user) " +
            "values (#{title},#{description},#{price},#{originalPrice},#{coverImg},#{pickupSpot},#{longitude},#{latitude}," +
            "#{categoryId},#{sellerId},1,0,#{createUser})")
    @Options(useGeneratedKeys = true, keyProperty = "id")
    void add(Goods goods);

    /** 列表 SQL 在 GoodsMapper.xml，可选条件下推到 SQL，不捞全表 */
    List<Goods> get(@Param("categoryId") Integer categoryId,
                     @Param("status") Integer status,
                     @Param("keyword") String keyword);

    @Select("select * from goods where id = #{id}")
    Goods detail(@Param("id") Long id);

    /** 定时任务按增量刷回浏览量，用增量而不是覆盖，避免并发丢数 */
    @Update("update goods set view_count = view_count + #{delta} where id = #{id}")
    int addViewCount(@Param("id") Long id, @Param("delta") Integer delta);

    /** SQL 在 GoodsMapper.xml，带 create_user 归属条件 */
    int update(@Param("goods") Goods goods, @Param("userId") Integer userId);

    @Update("update goods set status=#{status},update_time=now() where id = #{id} and create_user=#{createUser} and status in (1,3)")
    int status(@Param("createUser") Integer createUser, @Param("id") Long id, @Param("status") Integer status);

    @Delete("delete from goods where id = #{id} and create_user=#{createUser}")
    int delete(@Param("id") Long id, @Param("createUser") Integer createUser);

    @Select("select * from goods where create_user = #{createUser} order by create_time desc,id desc")
    List<Goods> mine(@Param("createUser") Integer createUser);

    /** 乐观锁：status=1 才改得动，返回 0 表示已被别人买走 */
    @Update("update goods set status=2,update_time=now() where id=#{id} and status=1")
    int markSold(@Param("id") Long id);

    /** 取消订单时把商品放回在售，否则商品永久卡在「已售出」 */
    @Update("update goods set status=1,update_time=now() where id=#{goodsId} and status=2")
    int restoreOnSale(@Param("goodsId") Long goodsId);

    /**
     * 用一条 UPDATE 语句，同时给多个商品加上各自不同的浏览量增量。
     * @param deltas
     * @return
     */
    int batchAddViewCount(@Param("deltas")Map<Long,Long> deltas);

    /**
     * rows少于批大小时间，补差这一批里哪些商品还在（为删key+摘脏和正常finalize分流）
     * @param ids
     * @return
     */
    List<Long> selectExistingIds(@Param("ids")List<Long> ids);

    // ---------- 新增功能用到的方法 ----------

    /** 按 id 批量查商品（附近闲置：GEOSEARCH 拿到 id 后回表拼数据） */
    List<Goods> selectByIds(@Param("ids") List<Long> ids);

    /** 有坐标的全部商品，启动时用来把 Redis GEO 补齐（Redis 重启后 GEO 会丢） */
    @Select("select id, longitude, latitude, status from goods where longitude is not null and latitude is not null")
    List<Goods> listGeoGoods();

    /** 某用户今天（自然日）已发布商品数，用于等级权益「每日发布上限」 */
    @Select("select count(*) from goods where create_user = #{userId} and create_time >= curdate()")
    int countTodayPublished(@Param("userId") Integer userId);
}
