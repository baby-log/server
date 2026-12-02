package com.babylog.biz.expense.vo;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * R4 费用记录出站 VO（K15 / M83，契约 {@code 37} 号 §六模型逐列）。
 *
 * <p><b>金额 Q9</b>：{@code amount}/{@code quantity}/{@code unitPrice} 恒为
 * {@link String}（JSON 带引号，如 {@code "12.50"}）；由 {@code ExpenseMoney.format}
 * 从 DECIMAL(10,2) 的 BigDecimal 显式转出，绝不依赖 {@code WriteLongAsString}
 * （该特性不覆盖 BigDecimal）。null 金额字段不输出（全局 NON_NULL）。
 *
 * <p><b>Long 全字符串</b>：{@code id}/{@code userId}/{@code childId}/
 * {@code productId}/{@code purchasedAt} 出站由 fastjson2
 * {@code WriteLongAsString} 序列化为字符串，与「JSON 里所有 Long 都是字符串」一致。
 *
 * <p><b>刻意不落</b>：{@code deleted}（软删标记，37 号 §六明写不下发）、
 * 审计四列（{@code create_by/create_time/update_by/update_time} 只留 DB 审计）、
 * {@code size_snapshot}（34 §10.2 不加第四快照列）、{@code receipt_attachment}
 * （Q8-3 首版不落列）、{@code version}/{@code server_updated_at}（非同步表）。
 *
 * <p><b>无业务布尔字段</b>：不存在 TINYINT 1/0 push 风险面（37 号 §六）。
 */
@Data
public class ExpenseVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 主键（雪花；JSON 字符串） */
    private Long id;

    /** 归属用户 id（服务端盖章；家庭共享列表可显示记录人；JSON 字符串） */
    private Long userId;

    /** 所属宝宝 id（NULL = 全家/共用，Q8-2；JSON 字符串） */
    private Long childId;

    /** 费用品类（12 值枚举） */
    private String category;

    /** 关联产品档案 id（可选；JSON 字符串） */
    private Long productId;

    /** 商品名快照 */
    private String productNameSnapshot;

    /** 品牌快照 */
    private String brandSnapshot;

    /** 规格快照 */
    private String specSnapshot;

    /** 金额（元），JSON 字符串，如 "12.50"（必填） */
    private String amount;

    /** 数量（可选），JSON 字符串 */
    private String quantity;

    /** 单价（可选），JSON 键 unitPrice、JSON 字符串 */
    private String unitPrice;

    /** 购买日期 epoch millis（JSON 字符串） */
    private Long purchasedAt;

    /** 渠道 */
    private String channel;

    /** 商家 */
    private String merchant;

    /** 备注 */
    private String note;
}
