package com.babylog.biz.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.babylog.starter.mybatis.domain.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;
import java.math.BigDecimal;

/**
 * R4 费用/购买记录（K15 / M83，E2 期一服务端专用表）。
 *
 * <p>契约：独立产品规划/37 号 §六模型定稿。本表<b>不进 SyncTable 枚举、不参与
 * /sync/changes、不参与 /sync/push</b>，与 bl_media_file / bl_notice / bl_ai_quota /
 * bl_kb_faq 五个专用表先例同口径（V2.2.18/19/20/21）。
 *
 * <p>没有 version / server_updated_at 同步四件套；软删走 BaseDO 的 deleted（@TableLogic），
 * 审计四列由 BaseDO 自动填充。表主键是雪花 ID，禁自增。
 *
 * <p>金额三列用 {@link BigDecimal} 承接（对应 DDL 的 DECIMAL(10,2)，全业务表首次定点小数，
 * 绝不照抄 VISIT.cost 的 Double）。<b>JSON 层不走本实体</b>：VO/DTO 用 String 承载金额，
 * fastjson2 对 String 天然输出带引号，不依赖全局 WriteLongAsString（该特性不覆盖 BigDecimal）；
 * 服务端在 Service 层用 ExpenseMoney 做 string 与 BigDecimal 的显式双向转换、
 * ROUND_HALF_UP 到 2 位后落库。这是 37 号 §五「金额字符串化须各端显式处理」的服务端落地。
 *
 * <p>user_id 恒由服务端按 app-user 裸 token 盖章，客户端绝不传（V2.2.18:9-10：漏写落
 * DEFAULT 0 拉不到）。读侧按 visibleUserIds 做 IN 过滤，不存在/无权不区分。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bl_expenses")
public class BlExpense extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 归属用户 id（服务端盖章；读侧 user_id IN visibleUserIds） */
    private Long userId;

    /** 所属宝宝 id（NULL = 全家/共用，Q8-2） */
    private Long childId;

    /** 费用品类（12 值枚举，见 expense.support.ExpenseCategory） */
    private String category;

    /** 关联产品档案 id（可选；JSON 键 productId，Long 字符串照抄 feedings 既有写法） */
    private Long productId;

    /** 商品名快照 */
    private String productNameSnapshot;

    /** 品牌快照 */
    private String brandSnapshot;

    /** 规格快照（可含 R3 的 model/size 文本） */
    private String specSnapshot;

    /** 金额（元），DECIMAL(10,2) 定点小数 */
    private BigDecimal amount;

    /** 数量（可选），DECIMAL(10,2) */
    private BigDecimal quantity;

    /** 单价（可选），DECIMAL(10,2)；JSON 键 unitPrice */
    private BigDecimal unitPrice;

    /** 购买日期 epoch millis；JSON 键 purchasedAt 为 Long 字符串 */
    private Long purchasedAt;

    /** 渠道 */
    private String channel;

    /** 商家 */
    private String merchant;

    /** 备注 */
    private String note;
}
