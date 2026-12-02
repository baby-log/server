package com.babylog.biz.expense;

import com.babylog.biz.api.enums.BabyLogErrorCode;
import com.babylog.biz.entity.BlExpense;
import com.babylog.biz.expense.controller.BabyLogExpenseController;
import com.babylog.biz.expense.support.ExpenseCategory;
import com.babylog.biz.mapper.BlExpenseMapper;
import com.babylog.biz.sync.store.SyncViewRegistry;
import com.babylog.biz.sync.support.SyncTable;
import com.babylog.starter.auth.account.StpAppUtil;
import cn.dev33.satoken.annotation.SaCheckLogin;
import com.baomidou.mybatisplus.annotation.TableName;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * R4 期一契约锁（K15 / M83）：把「不得扩张 / 不得进同步通道 / 逐列对齐 37 号模型」
 * 用纯反射与查表钉死，不启动 Spring 上下文、不连库。
 *
 * <p>命中验证清单：DDL 与 {@code 37} 号 §六模型逐列比对、{@code 19} 张
 * {@code SyncTable} 锁零改动、错误码 {@code 8480~8483} 段、12 品类枚举、
 * app 侧类级鉴权、5 个 REST 端点、{@code bl_expenses} 不进同步通道。
 */
class ExpenseContractLockTest {

    private static String ddl() throws Exception {
        try (InputStream in = ExpenseContractLockTest.class.getClassLoader()
                .getResourceAsStream("db/migration/V2.2.24__bl_expenses.sql")) {
            assertThat(in).as("V2.2.24__bl_expenses.sql 必须在 classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void ddlMatchesModelColumnByColumn() throws Exception {
        String sql = ddl();
        // 37 号 §六定稿的全部业务列 + 审计四列 + deleted
        for (String column : List.of(
                "`id`", "`user_id`", "`child_id`", "`category`", "`product_id`",
                "`product_name_snapshot`", "`brand_snapshot`", "`spec_snapshot`",
                "`amount`", "`quantity`", "`unit_price`", "`purchased_at`",
                "`channel`", "`merchant`", "`note`", "`deleted`",
                "`create_by`", "`create_time`", "`update_by`", "`update_time`")) {
            assertThat(sql).as("DDL 应含列 %s", column).contains(column);
        }
        // 金额三列定点小数 DECIMAL(10,2)：amount NOT NULL + quantity/unit_price 可空
        // 只数「列定义行」（以反引号开头），避开契约头注释里出现的同名说明文字
        long decimalColumns = Arrays.stream(sql.split("\n"))
                .map(String::trim)
                .filter(l -> l.startsWith("`") && l.contains("DECIMAL(10,2)"))
                .count();
        assertThat(decimalColumns).as("金额三列均 DECIMAL(10,2)").isEqualTo(3);
        assertThat(amountLine(sql)).contains("DECIMAL(10,2)").contains("NOT NULL");
        assertThat(quantityLine(sql)).contains("DECIMAL(10,2)").contains("DEFAULT NULL");
        assertThat(unitPriceLine(sql)).contains("DECIMAL(10,2)").contains("DEFAULT NULL");
        // 列定义行绝不出现浮点类型（注释里的「绝不照抄 DOUBLE」是说明文字，不参与本断言）
        for (String line : sql.split("\n")) {
            String def = line.trim();
            if (def.startsWith("`") && (def.contains("DOUBLE") || def.contains("FLOAT"))) {
                throw new AssertionError("金额/业务列不得用浮点类型: " + def);
            }
        }
        // 软删单列
        assertThat(deletedLine(sql)).contains("TINYINT(1)").contains("NOT NULL").contains("DEFAULT 0");
        // 无同步四件套 / 无小票 / 无第四快照列（带反引号的列名，避开注释文字）
        assertThat(sql).doesNotContain("`version`", "`server_updated_at`",
                "`receipt_attachment`", "`size_snapshot`");
        // E2 契约头：专用表不进 SyncTable / 不参与 /sync/changes
        assertThat(sql).contains("不进 SyncTable", "不参与 /sync/changes");
    }

    @Test
    void userIdIsNotNullWithoutDefaultWhileDeletedDefaultsZero() throws Exception {
        String sql = ddl();
        // V2.2.18 坑：user_id 必须 NOT NULL 且无 DEFAULT（漏写落 DEFAULT 0 拉不到）
        assertThat(userIdLine(sql)).contains("NOT NULL").doesNotContain("DEFAULT");
        assertThat(deletedLine(sql)).contains("DEFAULT 0");
    }

    // 行级提取：只取以 `列名` 开头的 DDL 定义行，避开契约头注释里出现的同名说明文字
    private static String columnLine(String sql, String column) {
        return Arrays.stream(sql.split("\n"))
                .map(String::trim)
                .filter(l -> l.startsWith("`" + column + "`"))
                .findFirst().orElse("");
    }

    private static String userIdLine(String sql) {
        return columnLine(sql, "user_id");
    }

    private static String amountLine(String sql) {
        return columnLine(sql, "amount");
    }

    private static String quantityLine(String sql) {
        return columnLine(sql, "quantity");
    }

    private static String unitPriceLine(String sql) {
        return columnLine(sql, "unit_price");
    }

    private static String deletedLine(String sql) {
        return columnLine(sql, "deleted");
    }

    @Test
    void nineteenSyncTablesLockUntouchedAndExpenseNotInSyncChannel() {
        // E1 第 20 张同步表会破坏的清单锁，E2 必须保持 19
        assertThat(SyncTable.values()).hasSize(19);
        assertThat(SyncViewRegistry.syncSpecs()).hasSize(19);
        // bl_expenses 不是任何 SyncTable 的 apiName（不进 /sync/changes、不进 /sync/push）
        assertThat(Arrays.stream(SyncTable.values())
                .noneMatch(t -> "bl_expenses".equalsIgnoreCase(t.apiName()))).isTrue();
        // 实体是独立业务实体，不是同步视图（sync 目录下视图实体才进 SyncViewRegistry）
        assertThat(BlExpense.class.getName()).startsWith("com.babylog.biz.entity.");
        assertThat(BlExpenseMapper.class.getName()).startsWith("com.babylog.biz.mapper.");
        // 表前缀命中 biz 白名单 bl_（ArchUnit A8）
        TableName tableName = BlExpense.class.getAnnotation(TableName.class);
        assertThat(tableName).isNotNull();
        assertThat(tableName.value()).isEqualTo("bl_expenses").startsWith("bl_");
    }

    @Test
    void expenseErrorCodesOccupy8480To8483() {
        List<BabyLogErrorCode> band = Arrays.stream(BabyLogErrorCode.values())
                .filter(e -> e.getCode() >= 8480 && e.getCode() <= 8483)
                .toList();
        assertThat(band).hasSize(4);
        assertThat(band.stream().map(Enum::name).toList())
                .containsExactlyInAnyOrder("EXPENSE_NOT_FOUND", "EXPENSE_CATEGORY_INVALID",
                        "EXPENSE_AMOUNT_INVALID", "EXPENSE_PURCHASED_AT_INVALID");
        assertThat(band.stream().map(BabyLogErrorCode::getCode).toList())
                .containsExactlyInAnyOrder(8480, 8481, 8482, 8483);
    }

    @Test
    void exactlyTwelveExpenseCategories() {
        assertThat(ExpenseCategory.values()).hasSize(12);
        assertThat(Arrays.stream(ExpenseCategory.values()).map(Enum::name).toList())
                .containsExactly("FORMULA", "SUPPLEMENT", "MEDICINE", "DIAPER",
                        "FOOD", "CARE", "CLOTHING", "TOY", "GEAR",
                        "MEDICAL_SERVICE", "SERVICE", "OTHER");
        // 与产品分类同名但语义不同：前 4 值存在，但 BOTTLE 绝不在费用品类里
        assertThat(ExpenseCategory.isValid("FORMULA")).isTrue();
        assertThat(ExpenseCategory.isValid("BOTTLE")).isFalse();
    }

    @Test
    void appControllerHasClassLevelLoginAndFiveEndpoints() {
        RequestMapping mapping = BabyLogExpenseController.class.getAnnotation(RequestMapping.class);
        assertThat(mapping).isNotNull();
        assertThat(mapping.value()).containsExactly("/app/babylog/expense");
        assertThat(BabyLogExpenseController.class.getAnnotation(RestController.class)).isNotNull();

        // 类级 @SaCheckLogin(app-user)：满足 A11，且不新增 @SaCheckPermission
        SaCheckLogin login = BabyLogExpenseController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).isNotNull();
        assertThat(login.type()).isEqualTo(StpAppUtil.TYPE);

        int posts = 0, gets = 0, puts = 0, deletes = 0;
        for (Method m : BabyLogExpenseController.class.getDeclaredMethods()) {
            if (m.getAnnotation(PostMapping.class) != null) {
                posts++;
            }
            if (m.getAnnotation(GetMapping.class) != null) {
                gets++;
            }
            if (m.getAnnotation(PutMapping.class) != null) {
                puts++;
            }
            if (m.getAnnotation(DeleteMapping.class) != null) {
                deletes++;
            }
            // 无方法级权限字符（37 §3.1：不新增 @SaCheckPermission）
            assertThat(m.getAnnotation(cn.dev33.satoken.annotation.SaCheckPermission.class))
                    .as("%s 不得有方法级权限字符", m.getName()).isNull();
        }
        assertThat(posts).isEqualTo(1);   // 新增
        assertThat(gets).isEqualTo(2);    // 分页 + 详情
        assertThat(puts).isEqualTo(1);    // 编辑
        assertThat(deletes).isEqualTo(1); // 软删
    }
}
