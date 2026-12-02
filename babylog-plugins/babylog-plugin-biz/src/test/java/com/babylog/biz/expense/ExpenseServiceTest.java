package com.babylog.biz.expense;

import com.babylog.biz.entity.BlExpense;
import com.babylog.biz.expense.dto.ExpensePageQuery;
import com.babylog.biz.expense.dto.ExpenseSaveCmd;
import com.babylog.biz.expense.service.ExpenseService;
import com.babylog.biz.expense.vo.ExpenseVO;
import com.babylog.biz.mapper.BlExpenseMapper;
import com.babylog.biz.sync.support.SyncAccessScope;
import com.babylog.biz.sync.support.SyncAccessScopeResolver;
import com.babylog.biz.sync.support.SyncCategory;
import com.babylog.common.core.exception.ServiceException;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * R4 费用服务契约单测（K15 / M83，契约 {@code 37} 号 §三 / §六 / §七）。
 *
 * <p>覆盖验证清单：{@code user_id} 盖章 / {@code visibleUserIds} 读侧过滤 /
 * 12 品类与金额·时间校验（8481/8482/8483）/ {@code child_id} 可空 /
 * 软删（逻辑删）/ 详情·编辑·删除归属校验（不存在与无权统一 8480）/ 编辑不改归属。
 *
 * <p>Mapper 与 ScopeResolver 走 Mockito（不连库）；金额真库 DECIMAL 精度另见
 * {@code ExpenseH2PrecisionTest}；JSON 字符串往返另见 {@code ExpenseJsonContractTest}。
 */
@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    private static final long USER_A = 1001L;
    private static final long USER_B = 2002L;
    private static final long OUTSIDER = 9999L;
    private static final long CHILD = 7L;
    private static final long EXPENSE_ID = 500L;
    private static final long PURCHASED_AT = 1737001800000L;

    @Mock
    private BlExpenseMapper mapper;
    @Mock
    private SyncAccessScopeResolver scopeResolver;

    private ExpenseService service;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        // page() 的 LambdaQueryWrapper.in(BlExpense::getUserId, ...) 会立即解析方法引用，
        // 单测 JVM 无 MP 启动引导，需先注册 TableInfo，否则 "can not find lambda cache"（同 NoticeServiceTest）。
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, BlExpense.class);
    }

    @BeforeEach
    void setUp() {
        service = new ExpenseService(mapper, scopeResolver);
        lenient().when(scopeResolver.resolveAccess(anyLong()))
                .thenReturn(familyScope(List.of(USER_A, USER_B)));
    }

    private static SyncAccessScope familyScope(List<Long> visible) {
        return new SyncAccessScope(9L, "OWNER", visible,
                EnumSet.allOf(SyncCategory.class), EnumSet.allOf(SyncCategory.class));
    }

    private static ExpenseSaveCmd cmd() {
        ExpenseSaveCmd cmd = new ExpenseSaveCmd();
        cmd.setCategory("FORMULA");
        cmd.setChildId(CHILD);
        cmd.setAmount("128.50");
        cmd.setQuantity("2");
        cmd.setUnitPrice("64.25");
        cmd.setPurchasedAt(PURCHASED_AT);
        cmd.setBrandSnapshot("爱他美");
        cmd.setNote("两罐");
        return cmd;
    }

    // ==================================================================
    // 1. user_id 盖章
    // ==================================================================

    @Test
    void createStampsUserIdFromTokenAndCmdCannotCarryUserId() throws Exception {
        // 入参 Cmd 连 userId 字段都不暴露，从源头杜绝客户端伪造归属
        assertThat(ExpenseSaveCmd.class.getDeclaredFields())
                .noneMatch(f -> "userId".equals(f.getName()));

        ArgumentCaptor<BlExpense> captor = ArgumentCaptor.forClass(BlExpense.class);
        ExpenseVO vo = service.create(USER_A, cmd());

        verify(mapper).insert(captor.capture());
        BlExpense row = captor.getValue();
        assertThat(row.getUserId()).isEqualTo(USER_A);       // 恒按 token 盖章
        assertThat(row.getDeleted()).isZero();
        assertThat(row.getAmount()).isEqualByComparingTo(new BigDecimal("128.50"));
        assertThat(row.getAmount().scale()).isEqualTo(2);   // DECIMAL(10,2)
        assertThat(vo.getAmount()).isEqualTo("128.50");     // VO 出站为字符串
        assertThat(vo.getUserId()).isEqualTo(USER_A);
    }

    @Test
    void childIdNullMeansFamilyShared() {
        ExpenseSaveCmd c = cmd();
        c.setChildId(null);   // NULL = 全家/共用（Q8-2）

        ArgumentCaptor<BlExpense> captor = ArgumentCaptor.forClass(BlExpense.class);
        ExpenseVO vo = service.create(USER_A, c);

        verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getChildId()).isNull();
        assertThat(vo.getChildId()).isNull();
    }

    // ==================================================================
    // 2. 校验：12 品类 / 金额 / 时间 → 8481 / 8482 / 8483
    // ==================================================================

    @Test
    void rejectsInvalidCategoryWith8481() {
        // Arrays.asList 允许 null 元素；List.of(...) 遇到 null 会在构造时抛 NPE
        for (String bad : Arrays.asList("", "  ", "BOTTLE", "formula", "UNKNOWN", null)) {
            ExpenseSaveCmd c = cmd();
            c.setCategory(bad);
            assertInvalid(() -> service.create(USER_A, c), 8481);
        }
        verify(mapper, never()).insert(any(BlExpense.class));
    }

    @Test
    void acceptsAllTwelveCategories() {
        for (String category : List.of("FORMULA", "SUPPLEMENT", "MEDICINE", "DIAPER",
                "FOOD", "CARE", "CLOTHING", "TOY", "GEAR", "MEDICAL_SERVICE", "SERVICE", "OTHER")) {
            ExpenseSaveCmd c = cmd();
            c.setCategory(category);
            service.create(USER_A, c);
        }
        verify(mapper, org.mockito.Mockito.times(12)).insert(any(BlExpense.class));
    }

    @Test
    void rejectsInvalidAmountWith8482() {
        // amount 必填 / 非法；quantity、unitPrice 给了就必须合法
        ExpenseSaveCmd c1 = cmd();
        c1.setAmount(null);
        assertInvalid(() -> service.create(USER_A, c1), 8482);
        ExpenseSaveCmd c2 = cmd();
        c2.setAmount("12.345");           // 超 2 位小数
        assertInvalid(() -> service.create(USER_A, c2), 8482);
        ExpenseSaveCmd c3 = cmd();
        c3.setAmount("-1");               // 负值
        assertInvalid(() -> service.create(USER_A, c3), 8482);
        ExpenseSaveCmd c4 = cmd();
        c4.setQuantity("abc");            // 可空字段给了非法值同样 8482
        assertInvalid(() -> service.create(USER_A, c4), 8482);
        ExpenseSaveCmd c5 = cmd();
        c5.setUnitPrice("100000000.00");  // 超 DECIMAL(10,2)
        assertInvalid(() -> service.create(USER_A, c5), 8482);
        verify(mapper, never()).insert(any(BlExpense.class));
    }

    @Test
    void optionalAmountsCanBeOmitted() {
        ExpenseSaveCmd c = cmd();
        c.setQuantity(null);
        c.setUnitPrice("  ");             // 空白串归一为 null（null 键缺省）
        ArgumentCaptor<BlExpense> captor = ArgumentCaptor.forClass(BlExpense.class);
        service.create(USER_A, c);
        verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getQuantity()).isNull();
        assertThat(captor.getValue().getUnitPrice()).isNull();
    }

    @Test
    void rejectsInvalidPurchasedAtWith8483() {
        ExpenseSaveCmd c1 = cmd();
        c1.setPurchasedAt(null);          // 缺省
        assertInvalid(() -> service.create(USER_A, c1), 8483);
        ExpenseSaveCmd c2 = cmd();
        c2.setPurchasedAt(0L);            // 非正
        assertInvalid(() -> service.create(USER_A, c2), 8483);
        ExpenseSaveCmd c3 = cmd();
        c3.setPurchasedAt(System.currentTimeMillis() + 3L * 24 * 60 * 60 * 1000); // 未来过远
        assertInvalid(() -> service.create(USER_A, c3), 8483);
        verify(mapper, never()).insert(any(BlExpense.class));
    }

    // ==================================================================
    // 3. visibleUserIds 读侧过滤
    // ==================================================================

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void pageFiltersByVisibleUserIdsAndDeletedIsLogicByTableLogic() {
        Page<BlExpense> empty = new Page<>(1, 10);
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(empty);

        ExpensePageQuery q = new ExpensePageQuery();
        q.setCategory("FORMULA");
        q.setChildId(CHILD);
        q.setMonthStart(PURCHASED_AT - 1000);
        q.setMonthEnd(PURCHASED_AT + 1000);
        service.page(USER_A, q);

        // getParamNameValuePairs() 定义在 AbstractWrapper/LambdaQueryWrapper 上，不在 Wrapper 接口上
        ArgumentCaptor<LambdaQueryWrapper> wrapper = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectPage(any(Page.class), wrapper.capture());
        String segment = wrapper.getValue().getSqlSegment();
        assertThat(segment).contains("IN");                  // user_id IN visibleUserIds
        // 可见集合恰为 {A, B}，不含 OUTSIDER
        assertThat(wrapper.getValue().getParamNameValuePairs().values())
                .contains(USER_A, USER_B)
                .doesNotContain(OUTSIDER);
        // 排序：purchased_at DESC, id ASC，绝不出现末尾 SQL 追加方法字面串
        assertThat(segment).contains("ORDER BY").contains("DESC").contains("ASC");
    }

    @Test
    void pageWithEmptyScopeReturnsEmptyWithoutQuerying() {
        when(scopeResolver.resolveAccess(anyLong()))
                .thenReturn(new SyncAccessScope(null, null, List.of(),
                        EnumSet.noneOf(SyncCategory.class), EnumSet.noneOf(SyncCategory.class)));
        var result = service.page(USER_A, new ExpensePageQuery());
        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isZero();
        verify(mapper, never()).selectPage(any(Page.class), any(Wrapper.class));
    }

    // ==================================================================
    // 4. 详情 / 编辑 / 删除的归属校验（不存在与无权统一 8480）
    // ==================================================================

    private BlExpense ownedRow(long id, long owner) {
        BlExpense row = new BlExpense();
        row.setId(id);
        row.setUserId(owner);
        row.setCategory("FORMULA");
        row.setAmount(new BigDecimal("10.00"));
        row.setPurchasedAt(PURCHASED_AT);
        row.setDeleted(0);
        return row;
    }

    @Test
    void detailReturnsOwnedRowAndAmountAsString() {
        when(mapper.selectById(EXPENSE_ID)).thenReturn(ownedRow(EXPENSE_ID, USER_B)); // 家庭成员可见
        ExpenseVO vo = service.detail(USER_A, EXPENSE_ID);
        assertThat(vo.getAmount()).isEqualTo("10.00");
        assertThat(vo.getUserId()).isEqualTo(USER_B);
    }

    @Test
    void notFoundAndInvisibleAreIndistinguishableWith8480() {
        // 不存在
        when(mapper.selectById(EXPENSE_ID)).thenReturn(null);
        assertInvalid(() -> service.detail(USER_A, EXPENSE_ID), 8480);
        assertInvalid(() -> service.update(USER_A, EXPENSE_ID, cmd()), 8480);
        assertInvalid(() -> service.remove(USER_A, EXPENSE_ID), 8480);

        // 无权（行属于 OUTSIDER，不在 visibleUserIds）
        when(mapper.selectById(EXPENSE_ID)).thenReturn(ownedRow(EXPENSE_ID, OUTSIDER));
        assertInvalid(() -> service.detail(USER_A, EXPENSE_ID), 8480);
        assertInvalid(() -> service.remove(USER_A, EXPENSE_ID), 8480);
        verify(mapper, never()).insert(any(BlExpense.class));
    }

    @Test
    void removeIsLogicDeleteViaDeleteById() {
        when(mapper.selectById(EXPENSE_ID)).thenReturn(ownedRow(EXPENSE_ID, USER_A));
        service.remove(USER_A, EXPENSE_ID);
        // @TableLogic：deleteById 生成 UPDATE ... SET deleted=1，不是物理删
        verify(mapper).deleteById(EXPENSE_ID);
    }

    @Test
    void updateKeepsOriginalOwnershipAndRevalidates() {
        when(mapper.selectById(EXPENSE_ID)).thenReturn(ownedRow(EXPENSE_ID, USER_B));
        ExpenseSaveCmd c = cmd();
        c.setAmount("99.90");
        c.setCategory("DIAPER");

        ArgumentCaptor<BlExpense> captor = ArgumentCaptor.forClass(BlExpense.class);
        ExpenseVO vo = service.update(USER_A, EXPENSE_ID, c);

        verify(mapper).updateById(captor.capture());
        BlExpense row = captor.getValue();
        assertThat(row.getUserId()).isEqualTo(USER_B);       // 归属不被编辑改写
        assertThat(row.getAmount()).isEqualByComparingTo(new BigDecimal("99.90"));
        assertThat(row.getCategory()).isEqualTo("DIAPER");
        assertThat(vo.getAmount()).isEqualTo("99.90");
    }

    private static void assertInvalid(Runnable action, int code) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(code);
    }
}
