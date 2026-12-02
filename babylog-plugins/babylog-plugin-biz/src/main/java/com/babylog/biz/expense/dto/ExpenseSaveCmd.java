package com.babylog.biz.expense.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * R4 费用记录新增 / 编辑入参（K15 / M83，契约 {@code 37} 号 §六）。
 *
 * <p><b>user_id 绝不入参</b>：归属用户恒由服务端按 app-user 裸 token 盖章
 * （{@code LoginContext.getUserId()}），本 Cmd 连字段都不暴露，从源头杜绝客户端
 * 伪造/越权（{@code V2.2.18:9-10} 教训：漏写落 DEFAULT 0 拉不到）。
 *
 * <p><b>金额 Q9</b>：{@code amount}/{@code quantity}/{@code unitPrice} 用 {@link String}
 * 承接（JSON 字符串），Service 层经 {@code ExpenseMoney.parse} 转 BigDecimal 落库。
 * {@code amount} 必填且合法，{@code quantity}/{@code unitPrice} 可空（null 键缺省）。
 *
 * <p><b>Long 全字符串</b>：{@code childId}/{@code productId}/{@code purchasedAt}
 * 由 fastjson2 反序列化时把 JSON 字符串转回 Long（全局契约），
 * 出站侧靠 {@code WriteLongAsString} 转回字符串，双端无精度损失。
 *
 * <p>{@code id} 不在此 Cmd：新增走 {@code POST}、编辑的 id 走路径变量
 * {@code PUT /app/babylog/expense/{id}}，避免客户端用 body 里的 id 改他人记录。
 */
@Data
public class ExpenseSaveCmd implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 费用品类（12 值枚举，见 ExpenseCategory）；必填，非法抛 8481 */
    private String category;

    /** 所属宝宝 id（NULL = 全家/共用，Q8-2）；JSON 字符串 → Long */
    private Long childId;

    /** 关联产品档案 id（可选）；序列化照抄 feedings.productId 既有写法 */
    private Long productId;

    /** 商品名快照 */
    private String productNameSnapshot;

    /** 品牌快照 */
    private String brandSnapshot;

    /** 规格快照（可含 R3 的 model/size 文本） */
    private String specSnapshot;

    /** 金额（元），必填；JSON 字符串，如 "12.50"；非法抛 8482 */
    private String amount;

    /** 数量（可选）；JSON 字符串；非法抛 8482 */
    private String quantity;

    /** 单价（可选）；JSON 键 unitPrice、JSON 字符串；非法抛 8482 */
    private String unitPrice;

    /** 购买日期 epoch millis；必填；JSON 字符串 → Long；缺省/未来过远抛 8483 */
    private Long purchasedAt;

    /** 渠道（电商/商超/母婴店/医院等自由文本） */
    private String channel;

    /** 商家 */
    private String merchant;

    /** 备注 */
    private String note;
}
