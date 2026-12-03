package com.babylog.biz.appearance;

import com.babylog.biz.appearance.dto.AppearancePrefSaveCmd;
import com.babylog.biz.appearance.service.AppearancePrefService;
import com.babylog.biz.appearance.vo.AppearancePrefVO;
import com.babylog.biz.entity.BlAppearancePref;
import com.babylog.biz.mapper.BlAppearancePrefMapper;
import com.babylog.common.core.exception.ServiceException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 外观偏好服务契约单测（链 C 首节点，契约 {@code 40} 号 §3.3 / §五 / §六）。
 *
 * <p>Mapper 走 Mockito（不连库）。覆盖：单账号读 / 无行默认不落库 / 脏值降级 /
 * 服务端盖章 / 两字段必填与非法枚举 1001 / 12 组合全合法 / upsert 两分支 /
 * 幂等 / 软删行复位 / 零同步副作用。H2 真库建表另见 {@code AppearancePrefH2Test}，
 * 契约锁另见 {@code AppearancePrefContractLockTest}。
 */
@ExtendWith(MockitoExtension.class)
class AppearancePrefServiceTest {

    private static final long USER_A = 1001L;
    private static final long USER_B = 2002L;
    private static final long ROW_ID = 500L;

    @Mock
    private BlAppearancePrefMapper mapper;

    private AppearancePrefService service;

    @BeforeEach
    void setUp() {
        service = new AppearancePrefService(mapper);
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

    // ==================================================================
    // 1. GET：单账号 / 无行默认不落库 / 脏值降级
    // ==================================================================

    @Test
    void getReadsOnlyCurrentUserSingleAccount() {
        when(mapper.selectVisibleByUserId(USER_A)).thenReturn(null);
        service.get(USER_A);
        verify(mapper).selectVisibleByUserId(USER_A);
        // 单账号：Service 无 SyncAccessScopeResolver 依赖（构造只有 Mapper 一个参数）
        assertThat(AppearancePrefService.class.getDeclaredConstructors()).hasSize(1);
        assertThat(AppearancePrefService.class.getDeclaredConstructors()[0].getParameterTypes())
                .containsExactly(BlAppearancePrefMapper.class);
    }

    @Test
    void getReturnsDefaultsWithoutInsertingWhenNoRow() {
        when(mapper.selectVisibleByUserId(USER_A)).thenReturn(null);
        AppearancePrefVO vo = service.get(USER_A);
        assertThat(vo.getSkin()).isEqualTo("A");
        assertThat(vo.getAppearanceMode()).isEqualTo("SYSTEM");
        // 惰性：GET 无行绝不落库
        verify(mapper, never()).insert(any(BlAppearancePref.class));
        verify(mapper, never()).overwriteById(anyLong(), any(), any(), anyLong(), any());
    }

    @Test
    void getDowngradesDirtyEnumsToDefaults() {
        when(mapper.selectVisibleByUserId(USER_A))
                .thenReturn(row(ROW_ID, USER_A, "Z", "bogus", 0));
        AppearancePrefVO vo = service.get(USER_A);
        assertThat(vo.getSkin()).isEqualTo("A");
        assertThat(vo.getAppearanceMode()).isEqualTo("SYSTEM");
    }

    @Test
    void getDowngradesOnlyTheDirtyField() {
        // 一个字段脏、一个合法：只降级脏字段，合法字段原样返回（不整体回落）
        when(mapper.selectVisibleByUserId(USER_A))
                .thenReturn(row(ROW_ID, USER_A, "C", "UNKNOWN", 0));
        AppearancePrefVO vo = service.get(USER_A);
        assertThat(vo.getSkin()).isEqualTo("C");
        assertThat(vo.getAppearanceMode()).isEqualTo("SYSTEM");
    }

    @Test
    void getKeepsValidStoredValues() {
        when(mapper.selectVisibleByUserId(USER_A))
                .thenReturn(row(ROW_ID, USER_A, "B", "NIGHT", 0));
        AppearancePrefVO vo = service.get(USER_A);
        assertThat(vo.getSkin()).isEqualTo("B");
        assertThat(vo.getAppearanceMode()).isEqualTo("NIGHT");
    }

    // ==================================================================
    // 2. PUT 校验：null / 缺字段 / 非法枚举 / 小写 → 1001
    // ==================================================================

    @Test
    void saveRejectsNullCmdWith1001() {
        assertInvalid(() -> service.save(USER_A, null), 1001);
        verifyNoWrites();
    }

    @Test
    void saveRejectsInvalidSkinAndModeWith1001() {
        // Arrays.asList 允许 null 元素；List.of(...) 遇 null 会构造时 NPE
        for (String bad : Arrays.asList("", "  ", "a", "D", "SYSTEM", null)) {
            assertInvalid(() -> service.save(USER_A, cmd(bad, "DARK")), 1001);
        }
        for (String bad : Arrays.asList("", "  ", "system", "AUTO", "A", null)) {
            assertInvalid(() -> service.save(USER_A, cmd("A", bad)), 1001);
        }
        verifyNoWrites();
    }

    @Test
    void saveAcceptsAllTwelveValidCombinations() {
        when(mapper.selectAnyByUserId(USER_A)).thenReturn(null);
        for (String skin : List.of("A", "B", "C")) {
            for (String mode : List.of("SYSTEM", "LIGHT", "DARK", "NIGHT")) {
                AppearancePrefVO vo = service.save(USER_A, cmd(skin, mode));
                assertThat(vo.getSkin()).isEqualTo(skin);
                assertThat(vo.getAppearanceMode()).isEqualTo(mode);
            }
        }
        verify(mapper, org.mockito.Mockito.times(12)).insert(any(BlAppearancePref.class));
    }

    // ==================================================================
    // 3. PUT upsert：盖章 / 两分支 / 幂等 / 软删复位 / 零副作用
    // ==================================================================

    @Test
    void saveStampsUserIdOnInsertAndCmdCannotCarryUserId() {
        assertThat(Arrays.stream(AppearancePrefSaveCmd.class.getDeclaredFields())
                .noneMatch(f -> "userId".equals(f.getName()))).isTrue();

        when(mapper.selectAnyByUserId(USER_A)).thenReturn(null);
        service.save(USER_A, cmd("C", "DARK"));

        ArgumentCaptor<BlAppearancePref> captor = ArgumentCaptor.forClass(BlAppearancePref.class);
        verify(mapper).insert(captor.capture());
        BlAppearancePref inserted = captor.getValue();
        assertThat(inserted.getUserId()).isEqualTo(USER_A);   // 恒按 token 盖章
        assertThat(inserted.getSkin()).isEqualTo("C");
        assertThat(inserted.getAppearanceMode()).isEqualTo("DARK");
        assertThat(inserted.getDeleted()).isZero();
        verify(mapper, never()).overwriteById(anyLong(), any(), any(), anyLong(), any());
    }

    @Test
    void saveOverwritesExistingRowAndRestoresSoftDeletedRow() {
        // 软删行（deleted=1）也要能被 PUT 拉回：查含软删行 → overwrite 复位 deleted=0
        when(mapper.selectAnyByUserId(USER_A))
                .thenReturn(row(ROW_ID, USER_A, "A", "SYSTEM", 1));
        AppearancePrefVO vo = service.save(USER_A, cmd("B", "NIGHT"));

        verify(mapper).overwriteById(eq(ROW_ID), eq("B"), eq("NIGHT"), eq(USER_A), any(LocalDateTime.class));
        verify(mapper, never()).insert(any(BlAppearancePref.class));
        assertThat(vo.getSkin()).isEqualTo("B");
        assertThat(vo.getAppearanceMode()).isEqualTo("NIGHT");
    }

    @Test
    void saveIsIdempotentWholeRowOverwrite() {
        // 同一请求体重复 PUT：第一次 insert、第二次 overwrite，结果 VO 一致、无累加
        when(mapper.selectAnyByUserId(USER_A)).thenReturn(null)
                .thenReturn(row(ROW_ID, USER_A, "B", "DARK", 0));
        AppearancePrefVO first = service.save(USER_A, cmd("B", "DARK"));
        AppearancePrefVO second = service.save(USER_A, cmd("B", "DARK"));
        assertThat(first.getSkin()).isEqualTo(second.getSkin());
        assertThat(first.getAppearanceMode()).isEqualTo(second.getAppearanceMode());
        verify(mapper, org.mockito.Mockito.times(1)).insert(any(BlAppearancePref.class));
        verify(mapper, org.mockito.Mockito.times(1))
                .overwriteById(anyLong(), any(), any(), anyLong(), any());
    }

    @Test
    void saveNeverTouchesOtherUsersRow() {
        // 即使库中查到别的用户行（理论上 UNIQUE + 单账号过滤不会发生），
        // Service 也只用当前 userId 盖章 / 定位，不接受 Cmd 里的归属
        when(mapper.selectAnyByUserId(USER_B)).thenReturn(null);
        service.save(USER_B, cmd("A", "LIGHT"));
        ArgumentCaptor<BlAppearancePref> captor = ArgumentCaptor.forClass(BlAppearancePref.class);
        verify(mapper).insert(captor.capture());
        assertThat(captor.getValue().getUserId()).isEqualTo(USER_B);
    }

    @Test
    void saveHasZeroSyncSideEffects() {
        when(mapper.selectAnyByUserId(USER_A)).thenReturn(null);
        service.save(USER_A, cmd("A", "SYSTEM"));
        // 只写本表：无非本表 Mapper 调用、无 notice / outbox / 同步端点参与（服务类单一依赖）
        verify(mapper).selectAnyByUserId(USER_A);
        verify(mapper).insert(any(BlAppearancePref.class));
        org.mockito.Mockito.verifyNoMoreInteractions(mapper);
    }

    private void verifyNoWrites() {
        verify(mapper, never()).insert(any(BlAppearancePref.class));
        verify(mapper, never()).overwriteById(anyLong(), any(), any(), anyLong(), any());
    }

    private static void assertInvalid(Runnable action, int code) {
        assertThatThrownBy(action::run)
                .isInstanceOf(ServiceException.class)
                .extracting(e -> ((ServiceException) e).getCode())
                .isEqualTo(code);
    }
}
