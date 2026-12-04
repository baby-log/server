package com.babylog.biz.appearance;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.babylog.biz.appearance.controller.AdminAppearancePrefController;
import com.babylog.biz.appearance.controller.BabyLogAppearancePrefController;
import com.babylog.biz.appearance.dto.AppearancePrefSaveCmd;
import com.babylog.biz.appearance.service.AppearancePrefService;
import com.babylog.biz.appearance.vo.AppearancePrefVO;
import com.babylog.biz.entity.BlAppearancePref;
import com.babylog.biz.mapper.BlAppearancePrefMapper;
import com.babylog.biz.sync.store.SyncViewRegistry;
import com.babylog.biz.sync.support.SyncTable;
import com.babylog.common.api.context.LoginUser;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.result.R;
import com.babylog.starter.auth.account.StpAppUtil;
import com.babylog.starter.auth.account.StpSysUtil;
import com.babylog.starter.core.context.LoginContext;
import com.baomidou.mybatisplus.annotation.TableName;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * sys 侧镜像端点契约锁（链 C · 层 2 · 链内首节点 ①，{@code 40} 号文末 §十五）。
 *
 * <p>与 {@code AppearancePrefContractLockTest}（app 侧 / 表 / Service 契约）、
 * {@code AdminExpensePermissionContractTest}（K16 sys 侧只读端点先例）并列，
 * 独立成类、不叠改既有测试。纯反射 + Mockito + {@code ScopedValue} 绑定登录态，
 * <b>不启动 Spring、不连库、不起服务</b>。
 *
 * <p>逐条钉死：① 类级 {@code @SaCheckLogin(StpSysUtil.TYPE)}、管理端前缀
 * {@code /babylog/appearance-pref}、无尾斜杠、恰好 GET + PUT、零方法级权限字符；
 * ② App 侧 {@code BabyLogAppearancePrefController} 仍是 app-user 单一路径（一行未改）；
 * ③ 两个 Controller 复用同一个 {@code AppearancePrefService} 与同一张表（不加列、
 * 不进 SyncTable、H2 夹具无需改）；④ 19 张 {@code SyncTable} 锁仍 19；
 * ⑤ 未认证 {@code 1002} 且不触达 Mapper；⑥ GET 用 sys userId 单账号读、
 * 无行 / 脏值降级 A × SYSTEM 且不落库；⑦ PUT 盖章 sys userId、整条覆盖；
 * ⑧ 非法枚举 / null 请求体 {@code 1001} 且零写入。
 */
@ExtendWith(MockitoExtension.class)
class AppearancePrefSysControllerContractTest {

    private static final long SYS_USER_ID = 3003L;
    private static final long ROW_ID = 700L;

    @Mock
    private BlAppearancePrefMapper mapper;

    private AppearancePrefService service;
    private AdminAppearancePrefController controller;

    @BeforeEach
    void setUp() {
        // 真实 Service + mock Mapper：让 1001 / 降级 / 盖章全部走生产代码路径
        service = new AppearancePrefService(mapper);
        controller = new AdminAppearancePrefController(service);
    }

    /** 用 ScopedValue 模拟 LoginContextFilter 绑定 sys-user 登录态（同 CodingControllerTest 体例） */
    private static <T> T asSysUser(Supplier<T> action) {
        return ScopedValue.where(LoginContext.KEY,
                new LoginUser(SYS_USER_ID, "admin", StpSysUtil.TYPE, null)).call(action::get);
    }

    private static AppearancePrefSaveCmd cmd(String skin, String mode) {
        AppearancePrefSaveCmd c = new AppearancePrefSaveCmd();
        c.setSkin(skin);
        c.setAppearanceMode(mode);
        return c;
    }

    private static BlAppearancePref row(long id, long userId, String skin, String mode, int deleted) {
        BlAppearancePref r = new BlAppearancePref();
        r.setId(id);
        r.setUserId(userId);
        r.setSkin(skin);
        r.setAppearanceMode(mode);
        r.setDeleted(deleted);
        return r;
    }

    private static void assertCode1001(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(1001);
    }

    // ==================================================================
    // 1. sys 侧 Controller 反射契约：类级鉴权 / 路径 / 恰好两方法
    // ==================================================================

    @Test
    void sysControllerHasClassLevelSysLoginAndExactlyTwoEndpoints() {
        RequestMapping mapping = AdminAppearancePrefController.class.getAnnotation(RequestMapping.class);
        assertThat(mapping).as("类级管理端前缀路径必须逐字 /babylog/appearance-pref").isNotNull();
        assertThat(mapping.value()).containsExactly("/babylog/appearance-pref");
        assertThat(mapping.value()[0]).as("端点不带尾斜杠（1004 坑）").doesNotEndWith("/");
        assertThat(AdminAppearancePrefController.class.getAnnotation(RestController.class)).isNotNull();

        SaCheckLogin login = AdminAppearancePrefController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).as("类级 sys 登录注解（P0 ArchUnit A11 鉴权信号）必须保留").isNotNull();
        assertThat(login.type()).isEqualTo(StpSysUtil.TYPE);
        assertThat(StpSysUtil.TYPE).isEqualTo("sys-user");

        int gets = 0, puts = 0, posts = 0, deletes = 0;
        for (Method m : AdminAppearancePrefController.class.getDeclaredMethods()) {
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
            assertThat(m.getAnnotation(SaCheckPermission.class))
                    .as("零方法级权限字符（用户自服务，不新增菜单行）— %s", m.getName()).isNull();
        }
        assertThat(gets).isEqualTo(1);
        assertThat(puts).isEqualTo(1);
        assertThat(posts).as("仅 GET + PUT，无 POST").isZero();
        assertThat(deletes).as("无 DELETE 端点").isZero();
    }

    // ==================================================================
    // 2. App 侧端点一行未改（四端依赖）
    // ==================================================================

    @Test
    void appControllerStaysAppUserAndSingleAppPathUntouched() {
        RequestMapping mapping = BabyLogAppearancePrefController.class.getAnnotation(RequestMapping.class);
        assertThat(mapping).isNotNull();
        assertThat(mapping.value()).containsExactly("/app/babylog/appearance-pref");
        SaCheckLogin login = BabyLogAppearancePrefController.class.getAnnotation(SaCheckLogin.class);
        assertThat(login).isNotNull();
        assertThat(login.type())
                .as("四端依赖的 App 端点必须保持 app-user，挂 sys 登录会把四端打死")
                .isEqualTo(StpAppUtil.TYPE);
        // 两条路径并存、互不覆盖：sys 镜像端点不取代 app 单一路径本身
        assertThat(mapping.value()[0]).isNotEqualTo(
                AdminAppearancePrefController.class.getAnnotation(RequestMapping.class).value()[0]);

        int appGets = 0, appPuts = 0;
        for (Method m : BabyLogAppearancePrefController.class.getDeclaredMethods()) {
            if (m.getAnnotation(GetMapping.class) != null) {
                appGets++;
            }
            if (m.getAnnotation(PutMapping.class) != null) {
                appPuts++;
            }
        }
        assertThat(appGets).as("app 侧仍恰好 1 个 GET").isEqualTo(1);
        assertThat(appPuts).as("app 侧仍恰好 1 个 PUT").isEqualTo(1);
    }

    // ==================================================================
    // 3. 复用同一 Service / 同一张表（不加列、不进 SyncTable、H2 无需改）
    // ==================================================================

    @Test
    void sysAndAppControllersReuseSameServiceAndSameTable() {
        assertThat(AdminAppearancePrefController.class.getDeclaredConstructors()).hasSize(1);
        assertThat(AdminAppearancePrefController.class.getDeclaredConstructors()[0].getParameterTypes())
                .containsExactly(AppearancePrefService.class);
        assertThat(BabyLogAppearancePrefController.class.getDeclaredConstructors()[0].getParameterTypes())
                .as("两个 Controller 注入的是同一个 Service 类型")
                .containsExactly(AppearancePrefService.class);
        assertThat(AppearancePrefService.class.getDeclaredConstructors()[0].getParameterTypes())
                .containsExactly(BlAppearancePrefMapper.class);

        TableName tableName = BlAppearancePref.class.getAnnotation(TableName.class);
        assertThat(tableName).isNotNull();
        assertThat(tableName.value()).isEqualTo("bl_appearance_pref");
        // 不加命名空间列：实体自身不声明 version / serverUpdatedAt / namespace
        assertThat(Arrays.stream(BlAppearancePref.class.getDeclaredFields()).map(java.lang.reflect.Field::getName))
                .doesNotContain("namespace", "accountType", "version", "serverUpdatedAt");
    }

    @Test
    void nineteenSyncTablesLockStillNineteenAndAppearanceNotInSyncChannel() {
        assertThat(SyncTable.values()).as("19 张 SyncTable 契约锁零改动").hasSize(19);
        assertThat(SyncViewRegistry.syncSpecs()).as("同步视图注册仍 19").hasSize(19);
        assertThat(Arrays.stream(SyncTable.values())
                .noneMatch(t -> "bl_appearance_pref".equalsIgnoreCase(t.apiName()))).isTrue();
    }

    // ==================================================================
    // 4. 运行时：未认证 1002 / GET 降级 / PUT 盖章与 1001
    // ==================================================================

    @Test
    void getWithoutLoginThrows1002AndNeverTouchesMapper() {
        assertThatThrownBy(() -> controller.get())
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(1002);
        verify(mapper, never()).selectVisibleByUserId(anyLong());
        verify(mapper, never()).selectAnyByUserId(anyLong());
    }

    @Test
    void getWithSysLoginUsesSysUserIdAndDefaultsWithoutInserting() {
        when(mapper.selectVisibleByUserId(SYS_USER_ID)).thenReturn(null);
        R<AppearancePrefVO> r = asSysUser(() -> controller.get());
        assertThat(r.isSuccess()).isTrue();
        assertThat(r.getData().getSkin()).isEqualTo("A");
        assertThat(r.getData().getAppearanceMode()).isEqualTo("SYSTEM");
        verify(mapper).selectVisibleByUserId(SYS_USER_ID);
        // 惰性：GET 无行绝不落库
        verify(mapper, never()).insert(any(BlAppearancePref.class));
        verify(mapper, never()).overwriteById(anyLong(), any(), any(), anyLong(), any());
    }

    @Test
    void getWithSysLoginDowngradesDirtyEnumsToDefaults() {
        when(mapper.selectVisibleByUserId(SYS_USER_ID))
                .thenReturn(row(ROW_ID, SYS_USER_ID, "Z", "bogus", 0));
        R<AppearancePrefVO> r = asSysUser(() -> controller.get());
        assertThat(r.getData().getSkin()).isEqualTo("A");
        assertThat(r.getData().getAppearanceMode()).isEqualTo("SYSTEM");

        when(mapper.selectVisibleByUserId(SYS_USER_ID))
                .thenReturn(row(ROW_ID, SYS_USER_ID, "C", "UNKNOWN", 0));
        R<AppearancePrefVO> partial = asSysUser(() -> controller.get());
        assertThat(partial.getData().getSkin()).isEqualTo("C");           // 合法字段原样
        assertThat(partial.getData().getAppearanceMode()).isEqualTo("SYSTEM"); // 脏字段降级
    }

    @Test
    void putWithSysLoginStampsSysUserIdAndOverwritesWholeRow() {
        when(mapper.selectAnyByUserId(SYS_USER_ID)).thenReturn(null);
        R<AppearancePrefVO> r = asSysUser(() -> controller.save(cmd("C", "NIGHT")));
        assertThat(r.isSuccess()).isTrue();
        assertThat(r.getData().getSkin()).isEqualTo("C");
        assertThat(r.getData().getAppearanceMode()).isEqualTo("NIGHT");

        ArgumentCaptor<BlAppearancePref> captor = ArgumentCaptor.forClass(BlAppearancePref.class);
        verify(mapper).insert(captor.capture());
        BlAppearancePref inserted = captor.getValue();
        assertThat(inserted.getUserId()).as("user_id 存 sys userId（LoginContext 盖章）")
                .isEqualTo(SYS_USER_ID);
        assertThat(inserted.getSkin()).isEqualTo("C");
        assertThat(inserted.getAppearanceMode()).isEqualTo("NIGHT");
        assertThat(inserted.getDeleted()).isZero();
        verify(mapper, never()).overwriteById(anyLong(), any(), any(), anyLong(), any());
    }

    @Test
    void putWithSysLoginRestoresSoftDeletedRowViaOverwrite() {
        when(mapper.selectAnyByUserId(SYS_USER_ID))
                .thenReturn(row(ROW_ID, SYS_USER_ID, "A", "SYSTEM", 1));
        R<AppearancePrefVO> r = asSysUser(() -> controller.save(cmd("B", "DARK")));
        assertThat(r.getData().getSkin()).isEqualTo("B");
        assertThat(r.getData().getAppearanceMode()).isEqualTo("DARK");
        verify(mapper).overwriteById(org.mockito.ArgumentMatchers.eq(ROW_ID),
                org.mockito.ArgumentMatchers.eq("B"), org.mockito.ArgumentMatchers.eq("DARK"),
                org.mockito.ArgumentMatchers.eq(SYS_USER_ID), any(java.time.LocalDateTime.class));
        verify(mapper, never()).insert(any(BlAppearancePref.class));
    }

    @Test
    void putRejectsInvalidEnumAndNullCmdWith1001AndZeroWrites() {
        Runnable badSkin = () -> asSysUser(() -> controller.save(cmd("Z", "DARK")));
        Runnable badMode = () -> asSysUser(() -> controller.save(cmd("A", "night")));
        Runnable nullCmd = () -> asSysUser(() -> controller.save(null));
        assertCode1001(badSkin);
        assertCode1001(badMode);
        assertCode1001(nullCmd);
        verify(mapper, never()).insert(any(BlAppearancePref.class));
        verify(mapper, never()).overwriteById(anyLong(), any(), any(), anyLong(), any());
    }
}
