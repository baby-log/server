package com.babylog.biz.expense.service;

import com.babylog.biz.api.enums.BabyLogErrorCode;
import com.babylog.biz.entity.BlExpense;
import com.babylog.biz.expense.dto.ExpensePageQuery;
import com.babylog.biz.expense.dto.ExpenseSaveCmd;
import com.babylog.biz.expense.support.ExpenseCategory;
import com.babylog.biz.expense.support.ExpenseMoney;
import com.babylog.biz.expense.vo.ExpenseVO;
import com.babylog.biz.mapper.BlExpenseMapper;
import com.babylog.biz.support.PageUtils;
import com.babylog.biz.sync.support.SyncAccessScope;
import com.babylog.biz.sync.support.SyncAccessScopeResolver;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.page.PageResult;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * R4 费用记录 REST 记账本服务（K15 / M83，契约 {@code 37} 号 §三 / §六 / §七）。
 *
 * <p><b>服务端专用表 / E2 期一</b>：{@code bl_expenses} 不进 {@code SyncTable}、
 * 不参与 {@code /sync/changes}、不进 {@code /sync/push}；本服务全走
 * {@code BlExpenseMapper} + LambdaWrapper，与五个专用表先例同口径。
 *
 * <p><b>user_id 盖章</b>：新增恒由服务端把 {@code userId}（来自 app-user 裸 token）写入，
 * 入参 {@code ExpenseSaveCmd} 连该字段都不暴露；编辑/删除不改归属。
 * 这是 {@code V2.2.18:9-10}「漏写落 DEFAULT 0 拉不到」的正向落地。
 *
 * <p><b>读侧家庭可见性</b>：所有读端点按
 * {@link SyncAccessScopeResolver#resolveAccess(long)} 的 {@code visibleUserIds()}
 * 做 {@code user_id IN (...)} 过滤；详情/编辑/删除用 {@link #requireVisible(long, long)}
 * 把「不存在」与「无权访问」统一收敛到 {@code 8480}，避免枚举探测（同 NoticeService）。
 *
 * <p><b>软删</b>：{@code deleted} 继承 {@code BaseDO} 的 {@code @TableLogic}，
 * {@code deleteById} 即 {@code UPDATE bl_expenses SET deleted=1 WHERE id=? AND deleted=0}；
 * 读侧由 {@code @TableLogic} 自动附加 {@code deleted=0}。这正是 {@code 37} §十三-7
 * 「bl_expenses 软删由 Service 层显式 deleted=1、<b>不经同步链路</b>」——不套同步表
 * {@code server_updated_at ON UPDATE} 游标那套，也不手写 version+1。
 *
 * <p><b>金额 Q9</b>：入参 String 经 {@link ExpenseMoney#parse(String)} 转 BigDecimal
 * （{@code DECIMAL(10,2)}、{@code ROUND_HALF_UP} 到 2 位），VO 经
 * {@link ExpenseMoney#format(BigDecimal)} 转回带引号字符串；DB 精度 2 位、无浮点尾差。
 *
 * <p><b>排序</b>：{@code purchased_at DESC, id ASC}，全部用 orderBy 方法，
 * 绝不出现末尾 SQL 追加方法字面串（ArchUnit A10 连注释都扫）。
 */
@Service
public class ExpenseService {

    /**
     * 允许的设备时钟超前容差（24h）：超过「现在 + 24h」判定为「未来时间过远」抛 8483。
     * 这是防御性边界值（非契约硬值），用于挡 epoch 误填/毫秒秒混淆，如实登记在实现留痕。
     */
    private static final long FUTURE_TOLERANCE_MS = 24L * 60 * 60 * 1000;

    /** DDL VARCHAR 上限，仅做防御性截断，避免超长触发 1406/500；不改变合法输入 */
    private static final int LEN_32 = 32;
    private static final int LEN_100 = 100;
    private static final int LEN_500 = 500;

    private final BlExpenseMapper mapper;
    private final SyncAccessScopeResolver scopeResolver;

    public ExpenseService(BlExpenseMapper mapper, SyncAccessScopeResolver scopeResolver) {
        this.mapper = mapper;
        this.scopeResolver = scopeResolver;
    }

    // ------------------------------------------------------------------
    // 1. 分页列表（读侧 visibleUserIds + deleted=0 + 按月/品类/宝宝筛选）
    // ------------------------------------------------------------------

    /**
     * 分页列表。读侧恒叠加 {@code user_id IN visibleUserIds}（不可由客户端绕过）；
     * {@code deleted=0} 由 {@code @TableLogic} 自动附加（同 {@code NoticeService#pull}）。
     *
     * <p>筛选：{@code category} 精确（不传=全部，非法值自然查不到、不抛 8481——
     * 8481 只约束写入）；{@code childId} 不传=全部（含 NULL 全家共用），传值=只看该宝宝；
     * {@code monthStart/monthEnd} 闭区间按 {@code purchased_at} 做按月筛选。
     */
    public PageResult<ExpenseVO> page(long userId, ExpensePageQuery query) {
        ExpensePageQuery q = query == null ? new ExpensePageQuery() : query;
        Set<Long> scope = scopeOf(userId);
        if (scope.isEmpty()) {
            return new PageResult<>(List.of(), 0L, q.getPageNum(), q.getPageSize());
        }
        String category = StringUtils.hasText(q.getCategory()) ? q.getCategory().trim() : null;
        LambdaQueryWrapper<BlExpense> wrapper = Wrappers.<BlExpense>lambdaQuery()
                .in(BlExpense::getUserId, scope)
                .eq(category != null, BlExpense::getCategory, category)
                .eq(q.getChildId() != null, BlExpense::getChildId, q.getChildId())
                .ge(q.getMonthStart() != null, BlExpense::getPurchasedAt, q.getMonthStart())
                .le(q.getMonthEnd() != null, BlExpense::getPurchasedAt, q.getMonthEnd())
                .orderByDesc(BlExpense::getPurchasedAt)
                .orderByAsc(BlExpense::getId);
        Page<BlExpense> page = mapper.selectPage(PageUtils.toMpPage(q), wrapper);
        List<ExpenseVO> rows = page.getRecords().stream().map(ExpenseService::toVO).toList();
        return PageUtils.toPageResult(page, rows);
    }

    // ------------------------------------------------------------------
    // 2. 详情（归属校验，不存在/无权不区分）
    // ------------------------------------------------------------------

    public ExpenseVO detail(long userId, long id) {
        return toVO(requireVisible(userId, id));
    }

    // ------------------------------------------------------------------
    // 3. 新增（服务端盖章 user_id）
    // ------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class)
    public ExpenseVO create(long userId, ExpenseSaveCmd cmd) {
        if (cmd == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        Fields fields = validate(cmd);
        BlExpense row = new BlExpense();
        applyFields(row, cmd, fields);
        row.setUserId(userId);   // 盖章：客户端绝不传
        row.setDeleted(0);       // 显式起始态；@TableLogic 亦会 fill
        mapper.insert(row);
        return toVO(row);
    }

    // ------------------------------------------------------------------
    // 4. 编辑（归属校验在前；不改 id / user_id / deleted）
    // ------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class)
    public ExpenseVO update(long userId, long id, ExpenseSaveCmd cmd) {
        if (cmd == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        // 先做归属校验：不存在/无权统一 8480，不因字段非法而暴露记录是否存在
        BlExpense row = requireVisible(userId, id);
        Fields fields = validate(cmd);
        applyFields(row, cmd, fields);
        // 只更新业务字段；user_id / id / deleted 保持原值（归属不可被编辑改写）
        mapper.updateById(row);
        return toVO(row);
    }

    // ------------------------------------------------------------------
    // 5. 软删（逻辑删，不经同步链路）
    // ------------------------------------------------------------------

    @Transactional(rollbackFor = Exception.class)
    public void remove(long userId, long id) {
        BlExpense row = requireVisible(userId, id);
        // @TableLogic：deleteById → UPDATE ... SET deleted=1 WHERE id=? AND deleted=0
        mapper.deleteById(row.getId());
    }

    // ------------------------------------------------------------------
    // 内部：校验 / 映射 / 可见性
    // ------------------------------------------------------------------

    /** 校验后的可落库字段集合（金额已转 BigDecimal、品类已归一化） */
    private record Fields(String category, BigDecimal amount, BigDecimal quantity,
                          BigDecimal unitPrice, long purchasedAt) {
    }

    private static Fields validate(ExpenseSaveCmd cmd) {
        // 品类：12 值枚举，空/非法 → 8481
        if (!ExpenseCategory.isValid(cmd.getCategory())) {
            throw new ServiceException(BabyLogErrorCode.EXPENSE_CATEGORY_INVALID);
        }
        String category = ExpenseCategory.normalize(cmd.getCategory());
        // 金额：amount 必填合法；quantity/unitPrice 可空（给了就必须合法）→ 8482
        BigDecimal amount = requireAmount(cmd.getAmount(), true);
        BigDecimal quantity = requireAmount(cmd.getQuantity(), false);
        BigDecimal unitPrice = requireAmount(cmd.getUnitPrice(), false);
        // 购买时间：缺省 / 非正 / 未来过远 → 8483
        long purchasedAt = requirePurchasedAt(cmd.getPurchasedAt());
        return new Fields(category, amount, quantity, unitPrice, purchasedAt);
    }

    private static BigDecimal requireAmount(String raw, boolean required) {
        if (raw == null || raw.isBlank()) {
            if (required) {
                throw new ServiceException(BabyLogErrorCode.EXPENSE_AMOUNT_INVALID);
            }
            return null;   // null 键缺省（全局 NON_NULL）
        }
        BigDecimal value = ExpenseMoney.parse(raw);
        if (value == null) {
            // 非数字 / 负值 / 小数位超限 / 超出 DECIMAL(10,2) 范围
            throw new ServiceException(BabyLogErrorCode.EXPENSE_AMOUNT_INVALID);
        }
        return value;
    }

    private static long requirePurchasedAt(Long value) {
        if (value == null || value <= 0) {
            // 缺省，或非 Long 字符串被反序列化成非法值（epoch millis 口径）
            throw new ServiceException(BabyLogErrorCode.EXPENSE_PURCHASED_AT_INVALID);
        }
        if (value > System.currentTimeMillis() + FUTURE_TOLERANCE_MS) {
            // 未来时间过远（挡 epoch 误填 / 秒·毫秒混淆）
            throw new ServiceException(BabyLogErrorCode.EXPENSE_PURCHASED_AT_INVALID);
        }
        return value;
    }

    private static void applyFields(BlExpense row, ExpenseSaveCmd cmd, Fields f) {
        row.setCategory(f.category());
        row.setChildId(cmd.getChildId());          // NULL = 全家/共用（Q8-2）
        row.setProductId(cmd.getProductId());
        row.setProductNameSnapshot(clip(cmd.getProductNameSnapshot(), LEN_100));
        row.setBrandSnapshot(clip(cmd.getBrandSnapshot(), LEN_100));
        row.setSpecSnapshot(clip(cmd.getSpecSnapshot(), LEN_100));
        row.setAmount(f.amount());
        row.setQuantity(f.quantity());
        row.setUnitPrice(f.unitPrice());
        row.setPurchasedAt(f.purchasedAt());
        row.setChannel(clip(cmd.getChannel(), LEN_32));
        row.setMerchant(clip(cmd.getMerchant(), LEN_100));
        row.setNote(clip(cmd.getNote(), LEN_500));
    }

    /** 去首尾空白 + 按 DDL VARCHAR(n) 上限防御性截断；空白串归一为 null（null 键缺省） */
    private static String clip(String value, int max) {
        if (value == null) {
            return null;
        }
        String text = value.trim();
        if (text.isEmpty()) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    /**
     * 归属校验：{@code selectById} 由 {@code @TableLogic} 自动滤掉 deleted=1，
     * 再比对 {@code visibleUserIds}；不存在与无权统一 {@code 8480}，避免枚举探测。
     */
    private BlExpense requireVisible(long userId, long id) {
        BlExpense row = mapper.selectById(id);
        if (row == null || !scopeOf(userId).contains(row.getUserId())) {
            throw new ServiceException(BabyLogErrorCode.EXPENSE_NOT_FOUND);
        }
        return row;
    }

    /** 家庭可见账号集合：无家庭时返回 {自己}（SyncAccessScope.singleUser）；null 防御 */
    private Set<Long> scopeOf(long userId) {
        SyncAccessScope access = scopeResolver.resolveAccess(userId);
        List<Long> visible = access == null ? null : access.visibleUserIds();
        return visible == null || visible.isEmpty() ? Set.of() : new HashSet<>(visible);
    }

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
