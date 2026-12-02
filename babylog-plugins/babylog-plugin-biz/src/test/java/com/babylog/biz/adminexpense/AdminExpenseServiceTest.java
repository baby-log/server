package com.babylog.biz.adminexpense;

import com.babylog.biz.adminexpense.service.AdminExpenseService;
import com.babylog.biz.entity.BlExpense;
import com.babylog.biz.expense.dto.ExpensePageQuery;
import com.babylog.biz.expense.vo.ExpenseVO;
import com.babylog.biz.mapper.BlExpenseMapper;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 管理端费用记录跨用户只读服务单测（K16 / 37 号 §3.1、§六、Q9）。
 *
 * <p>与 K15 {@code ExpenseServiceTest} 的分工：那边锁「app-user 家庭范围过滤 +
 * 写入校验 + 归属校验」，这边锁「sys 侧无 app-user userId ⇒ 跨用户全量只读、
 * 绝不叠加 visibleUserIds」，以及「出站 VO 与 App 侧逐列同口径（Q9 金额字符串）」。
 *
 * <p>Mapper 走 Mockito（不连库）；权限字符/菜单/只读边界另见
 * {@code AdminExpensePermissionContractTest}；金额真库 DECIMAL 精度另见
 * {@code ExpenseH2PrecisionTest}。
 */
@ExtendWith(MockitoExtension.class)
class AdminExpenseServiceTest {

    private static final long EXPENSE_ID = 500L;
    private static final long OTHER_USER = 2002L;   // 任意 app-user 家庭之外的归属
    private static final long CHILD = 7L;
    private static final long PURCHASED_AT = 1737001800000L;

    @Mock
    private BlExpenseMapper mapper;

    private AdminExpenseService service;

    @BeforeAll
    static void initMybatisPlusLambdaCache() {
        // page() 的 LambdaQueryWrapper 会立即解析方法引用；单测 JVM 无 MP 启动引导，
        // 需先注册 TableInfo，否则 "can not find lambda cache"（同 ExpenseServiceTest）。
        MapperBuilderAssistant assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "");
        TableInfoHelper.initTableInfo(assistant, BlExpense.class);
    }

    @BeforeEach
    void setUp() {
        service = new AdminExpenseService(mapper);
    }

    // ==================================================================
    // 1. 跨用户全量只读：绝不叠加 visibleUserIds
    // ==================================================================

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void pageIsCrossUserWithoutVisibleUserIdsFilter() {
        Page<BlExpense> empty = new Page<>(1, 10);
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(empty);

        ExpensePageQuery q = new ExpensePageQuery();
        q.setCategory("FORMULA");
        q.setChildId(CHILD);
        q.setMonthStart(PURCHASED_AT - 1000);
        q.setMonthEnd(PURCHASED_AT + 1000);
        service.page(q);

        // getParamNameValuePairs()/getSqlSegment() 定义在 AbstractWrapper 上，不在 Wrapper 接口上
        ArgumentCaptor<LambdaQueryWrapper> wrapper = ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(mapper).selectPage(any(Page.class), wrapper.capture());
        String segment = wrapper.getValue().getSqlSegment();
        assertThat(segment)
                .as("sys 登录态没有 app-user userId：跨用户全量只读，绝不叠加 user_id IN visibleUserIds")
                .doesNotContain("user_id")
                .doesNotContain(" IN ");
        // 筛选口径与 App 侧一致；排序 purchased_at DESC, id ASC（零末尾 SQL 追加方法）
        assertThat(segment).contains("ORDER BY").contains("DESC").contains("ASC");
        assertThat(wrapper.getValue().getParamNameValuePairs().values())
                .contains("FORMULA", CHILD, PURCHASED_AT - 1000, PURCHASED_AT + 1000);
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void pageWithNullQueryIsDefensive() {
        Page<BlExpense> empty = new Page<>(1, 10);
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(empty);

        var result = service.page(null);

        assertThat(result.getList()).isEmpty();
        assertThat(result.getTotal()).isZero();
        verify(mapper).selectPage(any(Page.class), any(Wrapper.class));
    }

    // ==================================================================
    // 2. Q9 出站：金额恒字符串、ROUND_HALF_UP 两位、null 键缺省
    // ==================================================================

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void pageMapsAmountsToQ9StringsAndNullKeysOmitted() {
        BlExpense row = row(EXPENSE_ID, OTHER_USER);
        row.setQuantity(null);                                  // 可空金额列 → null 键缺省
        row.setUnitPrice(new BigDecimal("64.255"));             // HALF_UP → "64.26"

        Page<BlExpense> page = new Page<>(1, 10);
        page.setRecords(List.of(row));
        page.setTotal(1);
        when(mapper.selectPage(any(Page.class), any(Wrapper.class))).thenReturn(page);

        var result = service.page(new ExpensePageQuery());

        assertThat(result.getTotal()).isEqualTo(1);
        assertThat(result.getList()).hasSize(1);
        ExpenseVO vo = result.getList().get(0);
        // 跨用户：行属于任意 app-user 家庭之外的归属，sys 侧照样可读
        assertThat(vo.getUserId()).isEqualTo(OTHER_USER);
        assertThat(vo.getAmount()).isEqualTo("10.00");          // Q9：带引号字符串、定点两位
        assertThat(vo.getUnitPrice()).isEqualTo("64.26");       // ROUND_HALF_UP
        assertThat(vo.getQuantity()).isNull();                  // 全局 NON_NULL，null 键缺省
        assertThat(vo.getPurchasedAt()).isEqualTo(PURCHASED_AT);
        assertThat(vo.getBrandSnapshot()).isEqualTo("爱他美");   // 与 App 侧 toVO 逐列一致
    }

    // ==================================================================
    // 3. 详情：跨用户可读；不存在统一 8480
    // ==================================================================

    @Test
    void detailReadsAnyOwnerAndAmountAsString() {
        when(mapper.selectById(EXPENSE_ID)).thenReturn(row(EXPENSE_ID, OTHER_USER));

        ExpenseVO vo = service.detail(EXPENSE_ID);

        assertThat(vo.getUserId()).isEqualTo(OTHER_USER);
        assertThat(vo.getAmount()).isEqualTo("10.00");
        verify(mapper).selectById(EXPENSE_ID);
    }

    @Test
    void detailNotFoundThrows8480() {
        when(mapper.selectById(EXPENSE_ID)).thenReturn(null);

        assertThatThrownBy(() -> service.detail(EXPENSE_ID))
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(8480);
        verify(mapper).selectById(EXPENSE_ID);
    }

    private static BlExpense row(long id, long owner) {
        BlExpense row = new BlExpense();
        row.setId(id);
        row.setUserId(owner);
        row.setChildId(CHILD);
        row.setCategory("FORMULA");
        row.setAmount(new BigDecimal("10.00"));
        row.setQuantity(new BigDecimal("2"));
        row.setUnitPrice(new BigDecimal("5.00"));
        row.setPurchasedAt(PURCHASED_AT);
        row.setBrandSnapshot("爱他美");
        row.setDeleted(0);
        return row;
    }
}
