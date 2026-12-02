package com.babylog.biz.expense.dto;

import com.babylog.common.core.page.PageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * R4 费用记录分页查询（K15 / M83，契约 {@code 37} 号 §六端点骨架）。
 *
 * <p>读侧恒叠加两个不可绕过的条件（由 Service 层强制，客户端无法关闭）：
 * {@code user_id IN visibleUserIds} + {@code deleted = 0}。本 Query 只提供
 * 「按月 / 品类 / 宝宝」业务筛选与分页，不提供 user_id 入参（越权红线）。
 *
 * <p>分页复用 {@link PageQuery} + {@code PageUtils.toMpPage} 先例；
 * 排序 {@code purchased_at DESC, id ASC}，绝不出现末尾 SQL 追加方法字面串（A10）。
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class ExpensePageQuery extends PageQuery {

    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "品类（12 值枚举，精确）；不传=全部")
    private String category;

    @Schema(description = "宝宝 id（精确）；不传=全部（含全家共用）；传值=只看该宝宝")
    private Long childId;

    @Schema(description = "购买时间下界（epoch millis，含）；配合 monthEnd 做按月筛选")
    private Long monthStart;

    @Schema(description = "购买时间上界（epoch millis，含）；配合 monthStart 做按月筛选")
    private Long monthEnd;
}
