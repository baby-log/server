package com.babylog.biz.media;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.babylog.biz.media.controller.AdminMediaController;
import com.babylog.biz.media.controller.BabyLogMediaController;
import com.babylog.biz.sync.store.SyncViewRegistry;
import com.babylog.biz.sync.support.SyncTable;
import com.babylog.starter.auth.account.StpAppUtil;
import com.babylog.starter.auth.account.StpSysUtil;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 媒体配额菜单权限契约（K15 / M83，服务端遗留 #1 / #2 收口）。
 *
 * <p>把「菜单 SQL perms ↔ 方法级注解 ↔ ui 已登记字符」三方逐字锁死，纯反射 + 读 SQL，
 * 不启动 Spring、不连库。与 {@code AdminControllerPermissionContractTest}
 * （硬编码 5 个历史 sys controller）并列、互不干扰 —— 本类是独立契约测试，
 * 不把 {@code AdminMediaController} 塞进那份历史清单，避免破坏既有 17-handler 契约。
 *
 * <p>命中验证清单：
 * <ul>
 *   <li>① V2.2.25 菜单三行、权限字符恰好是 ui 登记的 2 个、component 逐字对齐；</li>
 *   <li>② AdminMediaController 类级 sys 登录 + 5 个 handler 全部有 sys 体系方法级权限字符；</li>
 *   <li>③ 不新增第三个权限字符（逐字对应链不产生 ui 无按钮的字符）；</li>
 *   <li>④ App 端点 {@code quota} 保持 app-user、无方法级权限字符（#2 张力不误伤四端）；</li>
 *   <li>⑤ 19 张 SyncTable 锁零改动（本节点不碰同步通道）。</li>
 * </ul>
 */
class MediaAdminPermissionContractTest {

    private static final String MENU_SQL = "db/migration/V2.2.25__babylog_media_menu.sql";
    private static final Set<String> UI_PERMS = Set.of(
            "babylog:media:list", "babylog:media:adjust");

    /** handler 名 → 期望权限字符（与 V2.2.25 菜单 SQL、ui 按钮逐字一致） */
    private static final Map<String, String> EXPECTED_PERMS = buildExpectedPerms();

    private static Map<String, String> buildExpectedPerms() {
        Map<String, String> map = new HashMap<>();
        map.put("quota", "babylog:media:list");        // 新增 sys 只读端点（#2）
        map.put("adjust", "babylog:media:adjust");
        map.put("backends", "babylog:media:list");      // 诊断读归入 list
        map.put("runRetention", "babylog:media:adjust");// 运维写复用 adjust，不新增字符
        map.put("migrate", "babylog:media:adjust");     // 同上
        return map;
    }

    private static String menuSql() throws Exception {
        try (InputStream in = MediaAdminPermissionContractTest.class.getClassLoader()
                .getResourceAsStream(MENU_SQL)) {
            assertThat(in).as("V2.2.25__babylog_media_menu.sql 必须在 classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void menuSqlHasThreeRowsWithExactlyTheTwoUiPerms() throws Exception {
        String sql = menuSql();
        assertThat(sql).contains("(5070, 5000");
        assertThat(sql).contains("(5071, 5070");
        assertThat(sql).contains("(5072, 5070");
        // component 逐字对齐 ui 目录，否则 permission.ts 的 glob 装配退化 404
        assertThat(sql).contains("'babylog/mediaQuota/index'");
        assertThat(permChars(sql)).as("菜单权限字符必须恰好是 ui 已登记的 2 个")
                .containsExactlyInAnyOrderElementsOf(UI_PERMS);
        // 不改动 19 张同步表、不动应用版本：本迁移的执行语句只写 sys_menu。
        // 只检查「非注释行」——契约头注释里出现 bl_expenses / SyncTable 字样是说明文字，不参与断言
        String executable = Arrays.stream(sql.split("\n"))
                .map(String::trim)
                .filter(l -> !l.isEmpty() && !l.startsWith("--"))
                .collect(Collectors.joining("\n"));
        assertThat(executable).startsWith("INSERT IGNORE INTO sys_menu");
        assertThat(executable).doesNotContain("bl_expenses").doesNotContain("SyncTable")
                .doesNotContain("UPDATE").doesNotContain("DELETE");
    }

    @Test
    void everyAdminMediaHandlerHasSysPermissionMatchingMenuSql() {
        SaCheckLogin login = AdminMediaController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).as("类级 sys 登录注解（A11 信号）必须保留").isNotNull();
        assertThat(login.type()).isEqualTo(StpSysUtil.TYPE);

        Map<String, String> actual = new HashMap<>();
        for (Method method : AdminMediaController.class.getDeclaredMethods()) {
            if (Arrays.stream(method.getAnnotations()).noneMatch(a -> a.annotationType().getSimpleName()
                    .endsWith("Mapping"))) {
                continue;
            }
            SaCheckPermission perm = method.getAnnotation(SaCheckPermission.class);
            assertThat(perm).as("%s 缺方法级权限注解", method.getName()).isNotNull();
            assertThat(perm.type()).as("%s 必须是 sys 体系", method.getName())
                    .isEqualTo(StpSysUtil.TYPE);
            assertThat(perm.value()).as("%s 每端点恰好一个权限字符", method.getName()).hasSize(1);
            actual.put(method.getName(), perm.value()[0]);
        }
        assertThat(actual).as("5 个 handler 全覆盖且字符逐字对应")
                .containsExactlyInAnyOrderEntriesOf(EXPECTED_PERMS);
        assertThat(actual.values().stream().collect(Collectors.toSet()))
                .as("不得新增 ui 未登记的第三个权限字符")
                .containsExactlyInAnyOrderElementsOf(UI_PERMS);
    }

    @Test
    void appQuotaEndpointStaysAppUserWithoutSysPerms() throws Exception {
        SaCheckLogin login = BabyLogMediaController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).isNotNull();
        assertThat(login.type()).as("四端依赖的 App 端点必须保持 app-user 体系")
                .isEqualTo(StpAppUtil.TYPE);
        Method appQuota = BabyLogMediaController.class.getDeclaredMethod("quota", Long.class);
        assertThat(appQuota.getAnnotation(SaCheckPermission.class))
                .as("App 端点挂 sys 权限字符会把四端打死").isNull();
    }

    @Test
    void newSysReadEndpointIsReadOnlyAndSyncLockUntouched() throws Exception {
        Method quota = AdminMediaController.class.getDeclaredMethod("quota", Long.class);
        assertThat(quota.getAnnotation(org.springframework.web.bind.annotation.GetMapping.class))
                .isNotNull();
        // #2 服务端侧只新增读端点，不进同步通道
        assertThat(SyncTable.values()).hasSize(19);
        assertThat(SyncViewRegistry.syncSpecs()).hasSize(19);
        assertThat(Arrays.stream(SyncTable.values())
                .noneMatch(t -> "bl_media_quota".equalsIgnoreCase(t.tableName()))).isTrue();
    }

    private static Set<String> permChars(String sql) {
        Matcher matcher = Pattern.compile("'(babylog:media:[a-z]+)'").matcher(sql);
        Set<String> found = new java.util.HashSet<>();
        while (matcher.find()) {
            found.add(matcher.group(1));
        }
        return found;
    }
}
