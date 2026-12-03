package com.babylog.biz.appearance;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.babylog.biz.appearance.controller.BabyLogAppearancePrefController;
import com.babylog.biz.appearance.dto.AppearancePrefSaveCmd;
import com.babylog.biz.appearance.support.AppearanceMode;
import com.babylog.biz.appearance.support.AppearanceSkin;
import com.babylog.biz.appearance.vo.AppearancePrefVO;
import com.babylog.biz.entity.BlAppearancePref;
import com.babylog.biz.mapper.BlAppearancePrefMapper;
import com.babylog.biz.sync.store.SyncViewRegistry;
import com.babylog.biz.sync.support.SyncTable;
import com.babylog.starter.auth.account.StpAppUtil;
import com.baomidou.mybatisplus.annotation.TableName;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 链 C 首节点契约锁（契约 {@code 40} 号）：把「服务端专用表 / 单账号 / 两端点 /
 * 最窄契约面 / 19 张锁零改动」用纯反射与查表钉死，不启动 Spring、不连库。
 *
 * <p>命中验证清单：V2.2.29 DDL 逐列 + UNIQUE + 默认值、{@code 19} 张
 * {@code SyncTable} 锁零改动、三皮肤 / 四档枚举、类级鉴权、恰好 GET + PUT
 * 两端点、Cmd/VO 只含两个 String 字段、Mapper 注解 SQL 用 #{} 且能复位软删行。
 */
class AppearancePrefContractLockTest {

    private static String ddl() throws Exception {
        try (InputStream in = AppearancePrefContractLockTest.class.getClassLoader()
                .getResourceAsStream("db/migration/V2.2.29__bl_appearance_pref.sql")) {
            assertThat(in).as("V2.2.29__bl_appearance_pref.sql 必须在 classpath").isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String columnLine(String sql, String column) {
        return Arrays.stream(sql.split("\n"))
                .map(String::trim)
                .filter(l -> l.startsWith("`" + column + "`"))
                .findFirst().orElse("");
    }

    @Test
    void ddlMatchesModelColumnByColumn() throws Exception {
        String sql = ddl();
        // 40 号 §4.1 定稿：2 业务列 + deleted + 审计四列 + id
        for (String column : List.of("`id`", "`user_id`", "`skin`", "`appearance_mode`",
                "`deleted`", "`create_by`", "`create_time`", "`update_by`", "`update_time`")) {
            assertThat(sql).as("DDL 应含列 %s", column).contains(column);
        }
        // 单账号一行：UNIQUE(user_id)（40 号 §3.3 与 E2 的唯一实质差异）
        assertThat(sql).contains("UNIQUE KEY", "`user_id`");
        // 两个默认值（40 号 §6.1）
        assertThat(columnLine(sql, "skin")).contains("VARCHAR(8)").contains("NOT NULL").contains("DEFAULT 'A'");
        assertThat(columnLine(sql, "appearance_mode")).contains("VARCHAR(12)")
                .contains("NOT NULL").contains("DEFAULT 'SYSTEM'");
        // user_id 盖章坑：NOT NULL 且无 DEFAULT（V2.2.18:9-10）
        assertThat(columnLine(sql, "user_id")).contains("NOT NULL").doesNotContain("DEFAULT");
        // 软删单列
        assertThat(columnLine(sql, "deleted")).contains("TINYINT(1)").contains("NOT NULL").contains("DEFAULT 0");
        // 非同步表：无同步四件套；无 E2 业务列
        assertThat(sql).doesNotContain("`version`", "`server_updated_at`",
                "`child_id`", "`amount`", "`receipt_attachment`");
        // 专用表契约头
        assertThat(sql).contains("不进 SyncTable", "不参与 /sync/changes");
        // 表选项 / 注释口径
        assertThat(sql).contains("utf8mb4_unicode_ci").contains("按账号单账号读");
    }

    @Test
    void nineteenSyncTablesLockUntouchedAndAppearanceNotInSyncChannel() {
        // 40 号 §3.2：19 张锁零改动，本表不进任何锁范围
        assertThat(SyncTable.values()).hasSize(19);
        assertThat(SyncViewRegistry.syncSpecs()).hasSize(19);
        assertThat(Arrays.stream(SyncTable.values())
                .noneMatch(t -> "bl_appearance_pref".equalsIgnoreCase(t.apiName()))).isTrue();
        // 实体/Mapper 是独立业务实体，不是同步视图
        assertThat(BlAppearancePref.class.getName()).startsWith("com.babylog.biz.entity.");
        assertThat(BlAppearancePrefMapper.class.getName()).startsWith("com.babylog.biz.mapper.");
        // 表前缀命中 biz 白名单 bl_（ArchUnit A8）
        TableName tableName = BlAppearancePref.class.getAnnotation(TableName.class);
        assertThat(tableName).isNotNull();
        assertThat(tableName.value()).isEqualTo("bl_appearance_pref").startsWith("bl_");
        // 实体继承 BaseDO（审计四列 + deleted 软删），且自身不声明同步四件套
        assertThat(BlAppearancePref.class.getSuperclass().getSimpleName()).isEqualTo("BaseDO");
        for (Field f : BlAppearancePref.class.getDeclaredFields()) {
            assertThat(f.getName()).isNotIn("version", "serverUpdatedAt");
        }
    }

    @Test
    void exactlyThreeSkinsAndFourModesCaseSensitive() {
        assertThat(AppearanceSkin.values()).hasSize(3);
        assertThat(Arrays.stream(AppearanceSkin.values()).map(Enum::name).toList())
                .containsExactly("A", "B", "C");
        assertThat(AppearanceSkin.DEFAULT).isEqualTo("A");
        assertThat(AppearanceMode.values()).hasSize(4);
        assertThat(Arrays.stream(AppearanceMode.values()).map(Enum::name).toList())
                .containsExactly("SYSTEM", "LIGHT", "DARK", "NIGHT");
        assertThat(AppearanceMode.DEFAULT).isEqualTo("SYSTEM");
        // 大小写敏感：只收大写；未知值不合法
        assertThat(AppearanceSkin.isValid("A")).isTrue();
        assertThat(AppearanceSkin.isValid("a")).isFalse();
        assertThat(AppearanceSkin.isValid("D")).isFalse();
        assertThat(AppearanceMode.isValid("NIGHT")).isTrue();
        assertThat(AppearanceMode.isValid("night")).isFalse();
        assertThat(AppearanceMode.isValid("AUTO")).isFalse();
        assertThat(AppearanceSkin.isValid(null)).isFalse();
        assertThat(AppearanceMode.isValid(null)).isFalse();
    }

    @Test
    void appControllerHasClassLevelLoginAndExactlyTwoEndpoints() {
        RequestMapping mapping = BabyLogAppearancePrefController.class.getAnnotation(RequestMapping.class);
        assertThat(mapping).isNotNull();
        assertThat(mapping.value()).containsExactly("/app/babylog/appearance-pref");
        assertThat(mapping.value()[0]).as("端点不带尾斜杠（1004 坑）").doesNotEndWith("/");
        assertThat(BabyLogAppearancePrefController.class.getAnnotation(RestController.class)).isNotNull();

        // 类级 @SaCheckLogin(app-user)：满足 A11，且不新增 @SaCheckPermission
        SaCheckLogin login = BabyLogAppearancePrefController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).isNotNull();
        assertThat(login.type()).isEqualTo(StpAppUtil.TYPE);

        int gets = 0, puts = 0, posts = 0, deletes = 0;
        for (Method m : BabyLogAppearancePrefController.class.getDeclaredMethods()) {
            if (m.getAnnotation(GetMapping.class) != null) {
                gets++;
                assertThat(m.getAnnotation(GetMapping.class).value()).isEmpty();
            }
            if (m.getAnnotation(PutMapping.class) != null) {
                puts++;
                assertThat(m.getAnnotation(PutMapping.class).value()).isEmpty();
            }
            if (m.getAnnotation(PostMapping.class) != null) {
                posts++;
            }
            if (m.getAnnotation(DeleteMapping.class) != null) {
                deletes++;
            }
            assertThat(m.getAnnotation(cn.dev33.satoken.annotation.SaCheckPermission.class))
                    .as("%s 不得有方法级权限字符", m.getName()).isNull();
        }
        assertThat(gets).isEqualTo(1);
        assertThat(puts).isEqualTo(1);
        assertThat(posts).as("仅 GET + PUT，无 POST").isZero();
        assertThat(deletes).as("本节点无 DELETE 端点").isZero();
    }

    @Test
    void cmdAndVoExposeExactlyTwoStringFields() {
        // 40 号 §5.4「全项目最窄 REST 契约面」：2 个 String，零 Long/布尔/BigDecimal
        for (Class<?> type : List.of(AppearancePrefSaveCmd.class, AppearancePrefVO.class)) {
            List<Field> instanceFields = Arrays.stream(type.getDeclaredFields())
                    .filter(f -> !java.lang.reflect.Modifier.isStatic(f.getModifiers()))
                    .toList();
            assertThat(instanceFields).as("%s 只应有 2 个实例字段", type.getSimpleName()).hasSize(2);
            for (Field f : instanceFields) {
                assertThat(f.getType()).as("%s.%s 必须是 String", type.getSimpleName(), f.getName())
                        .isEqualTo(String.class);
            }
            assertThat(Arrays.stream(type.getDeclaredFields()).map(Field::getName))
                    .contains("skin", "appearanceMode");
        }
        // Cmd 从源头不暴露 userId / id / deleted（防越权，40 号 §5.2 盖章）
        assertThat(Arrays.stream(AppearancePrefSaveCmd.class.getDeclaredFields()).map(Field::getName))
                .doesNotContain("userId", "id", "deleted");
        // GET 无行兜底 = A × SYSTEM
        AppearancePrefVO defaults = AppearancePrefVO.defaults();
        assertThat(defaults.getSkin()).isEqualTo("A");
        assertThat(defaults.getAppearanceMode()).isEqualTo("SYSTEM");
    }

    @Test
    void mapperUsesBoundParamsAndCanRestoreSoftDeletedRow() throws Exception {
        // 三个自定义方法都在（40 号 §5.2 upsert 先查后插/改）
        Method visible = BlAppearancePrefMapper.class.getMethod("selectVisibleByUserId", long.class);
        Method any = BlAppearancePrefMapper.class.getMethod("selectAnyByUserId", long.class);
        Method overwrite = BlAppearancePrefMapper.class.getMethod("overwriteById", long.class,
                String.class, String.class, long.class, java.time.LocalDateTime.class);
        Select visibleSql = visible.getAnnotation(Select.class);
        Select anySqlAnno = any.getAnnotation(Select.class);
        Update overwriteSql = overwrite.getAnnotation(Update.class);
        assertThat(visibleSql).isNotNull();
        assertThat(anySqlAnno).isNotNull();
        assertThat(overwriteSql).isNotNull();

        // A12：只用 #{} 绑定，绝不出现字符串直插字面串
        for (String sql : List.of(visibleSql.value()[0], anySqlAnno.value()[0], overwriteSql.value()[0])) {
            assertThat(sql).as("自定义 SQL 用 #{} 绑定").contains("#{").doesNotContain("${");
        }
        // GET 显式 deleted = 0（单账号过滤，不走家庭可见）
        assertThat(visibleSql.value()[0])
                .contains("user_id = #{userId}").contains("deleted = 0")
                .doesNotContain("visibleUserIds");
        // PUT 查存在不带 deleted 条件，能命中软删行
        assertThat(anySqlAnno.value()[0]).contains("user_id = #{userId}").doesNotContain("deleted");
        // 覆盖分支复位 deleted = 0（40 号 §4.1）
        assertThat(overwriteSql.value()[0])
                .contains("deleted = 0").contains("skin = #{skin}").contains("appearance_mode = #{mode}");
    }
}
