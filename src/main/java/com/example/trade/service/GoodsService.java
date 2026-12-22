package com.example.trade.service;

import com.example.trade.entity.Goods;
import com.example.trade.entity.NearbyGoods;
import com.example.trade.entity.PageBean;

/**
 * @author maofan
 * @create 2026-10-26 10:18
 * 如果你愿意，我可以拿你项目里 GoodsServiceImpl.get()
 * 的真实 SQL，帮你改成延迟关联或游标分页版本。
 *
 * ① 延迟关联（覆盖索引 + 回表关联）：
 * select * from goods g join (select id from goods where ... limit 1000000,10) t on g.id = t.id
 * 先在索引上查到 id 再回表。
 * ② 游标分页（推荐）：
 * where id > 上一页最后的id order by id limit 10，
 * 翻页性能稳定，但只能顺序翻，不能跳页。
 */
public interface GoodsService {

    void add(Goods goods);

    /**
     * 商品列表（买家视角）。
     * @param categoryId 类目筛选，可为 null
     * @param status     状态筛选，可为 null（不筛选）
     * @param keyword    关键词模糊搜索，可为 null
     */
    PageBean<Goods> get(Integer pageNum, Integer pageSize, Integer categoryId, Integer status, String keyword);

    Goods detail(Long id);

    void update(Goods goods);

    /** 上架(1) / 下架(3) */
    void status(Long id, Integer status);

    void delete(Long id);

    PageBean<Goods> mine(Integer pageNum, Integer pageSize);

    /**
     * 附近闲置：Redis GEO 按距离找候选，回表过滤在售 + 类目，按距离升序返回。
     * @param lng      中心点经度（spot 为空时必填）
     * @param lat      中心点纬度（spot 为空时必填）
     * @param radiusKm 半径（公里），默认 2
     * @param categoryId 类目筛选，可为 null
     * @param spot     面交点名称（传了就按该点坐标查，可代替 lng/lat）
     */
    PageBean<NearbyGoods> nearby(Double lng, Double lat, Double radiusKm, Integer categoryId,
                                 String spot, Integer pageNum, Integer pageSize);
}
