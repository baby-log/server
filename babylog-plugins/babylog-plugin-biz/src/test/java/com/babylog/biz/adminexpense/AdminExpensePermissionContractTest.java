package com.babylog.biz.adminexpense;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.babylog.biz.adminexpense.controller.AdminExpenseController;
import com.babylog.biz.adminexpense.service.AdminExpenseService;
import com.babylog.biz.expense.controller.BabyLogExpenseController;
import com.babylog.biz.mapper.BlExpenseMapper;
import com.babylog.biz.sync.store.SyncViewRegistry;
import com.babylog.biz.sync.support.SyncTable;
import com.babylog.starter.auth.account.StpAppUtil;
import com.babylog.starter.auth.account.StpSysUtil;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 管理端费用记录只读页权限契约（K16 / 37 号 §3.1、§六、§十二-2）。
 *
 * <p>与 {@code MediaAdminPermissionContractTest}（K15 媒体配额）并列、互不干扰：
 * 都是独立契约测试，<b>不</b>把新 sys controller 塞进
 * {@code AdminControllerPermissionContractTest} 的硬编码 5-controller 历史清单
 * ——那份清单的 17/18-handler 规模下限与逐方法 {@code @SaCheckPermission} 断言
 * 只适用于「菜单 perms ↔ 方法级注解」双向锁的历史 sys 页；本节点按
 * {@code 37} §3.1 走「类级 sys 登录 + 零方法级权限字符」，另立一份契约锁。
 *
 * <p>纯反射 + 读 SQL，不启动 Spring、不连库。命中验证清单：
 * <ul>
 *   <li>① V2.2.27 菜单两行（5080/5081），权限字符恰好复用 V2.2.15 的
 *       {@code babylog:admin:list}（不新增孤儿字符），component 逐字对齐
 *       {@code babylog/expense/index}，visible=1（ui 页未落地前隐藏）；</li>
 *   <li>② 执行语句只 INSERT sys_menu，无 UPDATE/DELETE，不碰 bl_expenses；</li>
 *   <li>③ AdminExpenseController 类级 sys 登录 + 零方法级权限字符 + 恰好 2 个 GET；
 *       无 POST/PUT/DELETE（V2.2.15 只读边界）；</li>
 *   <li>④ App 侧 BabyLogExpenseController 保持 app-user 体系不被 sys 化；</li>
 *   <li>⑤ AdminExpenseService 只依赖 BlExpenseMapper，不依赖
 *       SyncAccessScopeResolver / LoginContext（sys 侧无 app-user userId）；</li>
 *   <li>⑥ 19 张 SyncTable 锁零改动，bl_expenses 仍不进同步通道；</li>
 *   <li>⑦ 新 controller 未被并入历史 5-controller 清单（避免破坏既有契约）。</li>
 * </ul>
 */
class AdminExpensePermissionContractTest {

    private static final String MENU_SQL = "db/migration/V2.2.27__babylog_expense_menu.sql";

    /** 复用 V2.2.15 运营只读页已有字符，37 §3.1 明确「不新增 @SaCheckPermission 权限字符」 */
    private static final String REUSED_PERM = "babylog:admin:list";

    private static String menuSql() throws Exception {
        try (InputStream in = AdminExpensePermissionContractTest.class.getClassLoader()
                .getResourceAsStream(MENU_SQL)) {
            assertThat(in).as("V2.2.27__babylog_expense_menu.sql 必须在 classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    /** 只取非注释执行行，避免契约头注释里的说明文字参与断言 */
    private static String executable(String sql) {
        return Arrays.stream(sql.split("\n"))
                .map(String::trim)
                .filter(l -> !l.isEmpty() && !l.startsWith("--"))
                .collect(Collectors.joining("\n"));
    }

    @Test
    void menuSqlHasTwoRowsReusingV2215PermOnly() throws Exception {
        String sql = menuSql();
        assertThat(sql).contains("(5080, 5000", "(5081, 5080");
        // component 逐字对齐 ui 目录，否则 permission.ts 的 glob 装配退化 404
        assertThat(sql).contains("'babylog/expense/index'");
        // 恰好一个权限字符，且是复用字符：不产生「没有菜单行/按钮对应的孤儿字符」
        assertThat(permChars(sql)).containsExactly(REUSED_PERM);
        // visible=1（隐藏）：ui views/babylog/expense/index.vue 由 K16 后续批次落地
        assertThat(sql).contains("12, 1, 0, 1, NOW(), 0)");
        // 号段隔离：5014 归 V2.2.26，5070~5072 归 V2.2.25，本批只用 5080/5081
        assertThat(sql).doesNotContain("(5014,", "(5070,", "(5071,", "(5072,");
    }

    @Test
    void menuSqlOnlyInsertsSysMenuRows() throws Exception {
        String body = executable(menuSql());
        assertThat(body).startsWith("INSERT IGNORE INTO sys_menu");
        // 不碰 19 张 SyncTable、不动 bl_expenses 数据、不改既有迁移（checksum 锁死）
        assertThat(body).doesNotContain("bl_expenses").doesNotContain("SyncTable")
                .doesNotContain("UPDATE").doesNotContain("DELETE")
                .doesNotContain("sys_role_menu");
        // 幂等重放口径与 V2.2.25 / V2.2.26 一致
        assertThat(body).contains("INSERT IGNORE");
    }

    @Test
    void adminExpenseControllerIsSysLoginOnlyAndReadOnly() {
        RequestMapping mapping = AdminExpenseController.class.getAnnotation(RequestMapping.class);
        assertThat(mapping).as("类级路径必须逐字 /babylog/expense（ui 费用页前缀）").isNotNull();
        assertThat(mapping.value()).containsExactly("/babylog/expense");
        assertThat(AdminExpenseController.class.getAnnotation(RestController.class)).isNotNull();

        SaCheckLogin login = AdminExpenseController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).as("类级 sys 登录注解（P0 ArchUnit A11 鉴权信号）必须保留").isNotNull();
        assertThat(login.type()).isEqualTo(StpSysUtil.TYPE);

        int gets = 0, posts = 0, puts = 0, deletes = 0;
        for (Method m : AdminExpenseController.class.getDeclaredMethods()) {
            if (m.getAnnotation(GetMapping.class) != null) {
                gets++;
            }
            if (m.getAnnotation(PostMapping.class) != null) {
                posts++;
            }
            if (m.getAnnotation(PutMapping.class) != null) {
                puts++;
            }
            if (m.getAnnotation(DeleteMapping.class) != null) {
                deletes++;
            }
            assertThat(m.getAnnotation(SaCheckPermission.class))
                    .as("37 §3.1：零方法级权限字符 —— %s", m.getName()).isNull();
        }
        assertThat(gets).as("只读页恰好 /page 与 /{id} 两个 GET").isEqualTo(2);
        assertThat(posts + puts + deletes)
                .as("只读边界：写入一律走 App 侧端点，管理端不提供增/改/删/导出").isZero();
    }

    @Test
    void appExpenseControllerStaysAppUserUntouched() {
        RequestMapping mapping = BabyLogExpenseController.class.getAnnotation(RequestMapping.class);
        assertThat(mapping).isNotNull();
        assertThat(mapping.value()).containsExactly("/app/babylog/expense");
        SaCheckLogin login = BabyLogExpenseController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).isNotNull();
        assertThat(login.type())
                .as("四端依赖的 App 端点必须保持 app-user 体系，挂 sys 登录会把四端打死")
                .isEqualTo(StpAppUtil.TYPE);
    }

    @Test
    void adminExpenseServiceDoesNotDependOnAppUserScope() {
        // sys 登录态没有 app-user userId；服务不得引入 visibleUserIds 归属过滤的依赖
        assertThat(AdminExpenseService.class.getDeclaredConstructors()).hasSize(1);
        assertThat(AdminExpenseService.class.getDeclaredConstructors()[0].getParameterTypes())
                .containsExactly(BlExpenseMapper.class);
        for (var ctor : AdminExpenseService.class.getDeclaredConstructors()) {
            assertThat(Arrays.stream(ctor.getParameterTypes())
                    .map(Class::getName)
                    .noneMatch(n -> n.contains("SyncAccessScope") || n.contains("LoginContext")))
                    .as("不得依赖 SyncAccessScopeResolver / LoginContext").isTrue();
        }
        // 只暴露读方法：page / detail（写入端点不存在）
        Set<String> publicMethods = Arrays.stream(AdminExpenseService.class.getDeclaredMethods())
                .filter(m -> java.lang.reflect.Modifier.isPublic(m.getModifiers()))
                .map(Method::getName)
                .collect(Collectors.toSet());
        assertThat(publicMethods).containsExactlyInAnyOrder("page", "detail");
    }

    @Test
    void nineteenSyncTablesLockAndExpenseNotInSyncChannel() {
        assertThat(SyncTable.values()).hasSize(19);
        assertThat(SyncViewRegistry.syncSpecs()).hasSize(19);
        assertThat(Arrays.stream(SyncTable.values())
                .noneMatch(t -> "bl_expenses".equalsIgnoreCase(t.apiName()))).isTrue();
    }

    @Test
    void adminExpenseControllerIsNotMergedIntoLegacyFiveControllerList() throws Exception {
        Class<?> legacy = Class.forName("com.babylog.biz.admin.AdminControllerPermissionContractTest");
        Field field = legacy.getDeclaredField("ADMIN_CONTROLLERS");
        field.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<Class<?>> controllers = (List<Class<?>>) field.get(null);
        assertThat(controllers).hasSize(5)
                .as("历史清单只锁 5 个「菜单 perms ↔ 方法级注解」双向对齐的 sys 页")
                .doesNotContain(AdminExpenseController.class);
    }

    /** 抽取执行行里带单引号的 babylog: 权限字符（注释里的裸文本不参与） */
    private static Set<String> permChars(String sql) {
        Matcher matcher = Pattern.compile("'(babylog:[a-zA-Z:]+)'").matcher(executable(sql));
        Set<String> found = new HashSet<>();
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }
}
