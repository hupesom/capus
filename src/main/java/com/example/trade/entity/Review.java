package com.example.trade.entity;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 买卖互评。trade 里没有「商家」角色，只有 buyer / seller 两个普通用户，
 * 所以评价对象挂在 user.id 上，role 标记方向：1=买家评卖家，2=卖家评买家。
 */
@Data
public class Review {
    private Long id;

    @NotNull(message = "订单id不能为空")
    private Long orderId;

    private Long goodsId;
    private Integer reviewerId;
    private Integer revieweeId;
    /** 1 买家评卖家，2 卖家评买家；服务端按订单和当前用户自动判定 */
    private Integer role;

    @NotNull(message = "评分不能为空")
    @Min(value = 1, message = "评分最低 1 星")
    @Max(value = 5, message = "评分最高 5 星")
    private Integer rating;

    @Size(max = 500, message = "评价内容最多 500 字")
    private String content;

    private LocalDateTime createTime;

    /** 非表字段：列表查询时 join user / goods 拼出来的展示信息 */
    private String reviewerNickname;
    private String revieweeNickname;
    private String goodsTitle;
}
