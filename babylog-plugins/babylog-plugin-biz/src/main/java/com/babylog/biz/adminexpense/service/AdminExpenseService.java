package com.babylog.biz.adminexpense.service;

import com.babylog.biz.api.enums.BabyLogErrorCode;
import com.babylog.biz.entity.BlExpense;
import com.babylog.biz.expense.dto.ExpensePageQuery;
import com.babylog.biz.expense.support.ExpenseMoney;
import com.babylog.biz.expense.vo.ExpenseVO;
import com.babylog.biz.mapper.BlExpenseMapper;
import com.babylog.biz.support.PageUtils;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.page.PageResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 管理端 · 费用记录跨用户只读服务（K16 / 37 号 §3.1、§六）。
 *
 * <p><b>与 App 侧 {@code ExpenseService} 的本质区别</b>：App 侧按
 * {@code visibleUserIds()} 做家庭范围过滤，userId 来自 app-user 裸 token；
 * sys 登录态<b>没有 app-user userId</b>，且这里是 {@code AdminConsoleController}
 * 同款「运营跨用户查看全量」视角，故不做归属过滤。写入端点一律不提供
 * （{@code V2.2.15} 只读边界），费用数据的增改删永远走 App 侧。
 *
 * <p><b>零叠改 K15</b>：{@code ExpenseService#toVO} 是 private 且 {@code expense/}
 * 整目录为 K15 未提交产出不得修改，故本类自带一份出站映射；
 * {@code ExpenseVO}/{@code ExpensePageQuery}/{@code BlExpenseMapper}/{@code ExpenseMoney}
 * 只引用、不编辑。金额 Q9 字符串口径由 {@code ExpenseMoney.format} 保证，
 * 与 App 侧逐字一致（ui 管理端与四端共用一套 {@code ExpenseVO} 类型）。
 *
 * <p><b>E2 专用表</b>：{@code bl_expenses} 不进 {@code SyncTable}、不参与
 * {@code /sync/changes} / {@code /sync/push}；{@code deleted=0} 由
 * {@code BaseDO.@TableLogic} 自动附加。排序用 orderBy 方法，零
 * 末尾 SQL 追加方法字面串（ArchUnit A10）。
 */
@Service
public class AdminExpenseService {

    private final BlExpenseMapper mapper;

    public AdminExpenseService(BlExpenseMapper mapper) {
        this.mapper = mapper;
    }

    /** 跨用户分页：筛选口径与 App 侧一致，唯独不叠加 visibleUserIds（运营全量只读）。 */
    public PageResult<ExpenseVO> page(ExpensePageQuery query) {
        ExpensePageQuery q = query == null ? new ExpensePageQuery() : query;
        String category = StringUtils.hasText(q.getCategory()) ? q.getCategory().trim() : null;
        LambdaQueryWrapper<BlExpense> wrapper = Wrappers.<BlExpense>lambdaQuery()
                .eq(category != null, BlExpense::getCategory, category)
                .eq(q.getChildId() != null, BlExpense::getChildId, q.getChildId())
                .ge(q.getMonthStart() != null, BlExpense::getPurchasedAt, q.getMonthStart())
                .le(q.getMonthEnd() != null, BlExpense::getPurchasedAt, q.getMonthEnd())
                .orderByDesc(BlExpense::getPurchasedAt)
                .orderByAsc(BlExpense::getId);
        Page<BlExpense> page = mapper.selectPage(PageUtils.toMpPage(q), wrapper);
        List<ExpenseVO> rows = page.getRecords().stream().map(AdminExpenseService::toVO).toList();
        return PageUtils.toPageResult(page, rows);
    }

    /** 详情：不存在（含已软删）统一 8480，不区分「无权访问」（sys 侧本就全量可见）。 */
    public ExpenseVO detail(long id) {
        BlExpense row = mapper.selectById(id);
        if (row == null) {
            throw new ServiceException(BabyLogErrorCode.EXPENSE_NOT_FOUND);
        }
        return toVO(row);
    }

    /** 出站映射：字段集与 App 侧 ExpenseService#toVO 逐列一致（不叠改那份 private 方法）。 */
    private static ExpenseVO toVO(BlExpense row) {
        ExpenseVO vo = new ExpenseVO();
        vo.setId(row.getId());
        vo.setUserId(row.getUserId());
        vo.setChildId(row.getChildId());
        vo.setCategory(row.getCategory());
        vo.setProductId(row.getProductId());
        vo.setProductNameSnapshot(row.getProductNameSnapshot());
        vo.setBrandSnapshot(row.getBrandSnapshot());
        vo.setSpecSnapshot(row.getSpecSnapshot());
        vo.setAmount(ExpenseMoney.format(row.getAmount()));
        vo.setQuantity(ExpenseMoney.format(row.getQuantity()));
        vo.setUnitPrice(ExpenseMoney.format(row.getUnitPrice()));
        vo.setPurchasedAt(row.getPurchasedAt());
        vo.setChannel(row.getChannel());
        vo.setMerchant(row.getMerchant());
        vo.setNote(row.getNote());
        return vo;
    }
}
