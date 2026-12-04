package com.babylog.biz.appearance.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.babylog.biz.appearance.dto.AppearancePrefSaveCmd;
import com.babylog.biz.appearance.service.AppearancePrefService;
import com.babylog.biz.appearance.vo.AppearancePrefVO;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.result.R;
import com.babylog.starter.auth.account.StpSysUtil;
import com.babylog.starter.core.context.LoginContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理端（后台 ui）外观偏好 sys 侧镜像端点（链 C · 层 2 · 链内首节点 ①，
 * Q3B / {@code 40} 号文末 §十五 契约修订；龙哥 2026-12-03 23:02 ⑤ 拍「乙」）。
 *
 * <p><b>病根与处置</b>：后台 ui 走 sys-user（{@code /system/auth/login}、管理端前缀
 * {@code /babylog/**}），而 {@code 40} 号 §五定稿的 {@code /app/babylog/appearance-pref}
 * 是 app-user 鉴权（{@code StpAppUtil.TYPE}）；两套 {@code StpLogic} 隔离，
 * sys token 打 app 端点预期 {@code 1002}。按乙口径新增本类：类级
 * {@code @SaCheckLogin(type = StpSysUtil.TYPE)}、路径切管理端前缀
 * {@code /babylog/appearance-pref}（照 K15/K16 {@code media/quota} 先例）；
 * <b>App 侧 {@link BabyLogAppearancePrefController} 一行不改</b>。
 *
 * <p><b>复用而非复制</b>：直接注入同一个 {@link AppearancePrefService}、同一张
 * {@code bl_appearance_pref} 表（{@code V2.2.29}，{@code UNIQUE(user_id)}），
 * 不加列、不进 {@code SyncTable}、不改 H2 夹具；{@code user_id} 存 sys userId
 * （{@link LoginContext#getUserId()}，由 {@code LoginContextFilter} 统一遍历多套
 * {@code StpLogic} 填充）。同一自然人若同时使用 App 端与后台 ui，两端 userId 同源
 * {@code sys_user.id} ⇒ 天然共享同一行偏好（最后写入胜，{@code 40} 号 §6.2）；
 * 该实读结论随本节点四问报告如实登记，不改写 {@code 40} §14.2 乙口径、不改表结构。
 *
 * <p><b>端点</b>：仅 GET + PUT 两方法、路径不带尾斜杠（{@code 1004} 坑）、
 * 零方法级 {@code @SaCheckPermission}（用户自服务，非管理端菜单项，规避 {@code 37}
 * §十二-2 菜单行 SQL 遗留面）。GET 无行 / 脏值降级 A × SYSTEM 且<b>不落库</b>；
 * PUT 两字段必填整条覆盖、非法枚举 {@code 1001}（Service {@code requireValid}）、
 * 未认证 {@code 1002}（类级 {@code @SaCheckLogin} 拦截 +
 * {@code currentUserId()} 的 {@code null} 兜底）。类级鉴权满足 P0 ArchUnit A11，
 * 无需新增 {@code ANONYMOUS_ENDPOINTS} 登记。
 */
@Tag(name = "后台外观偏好（管理端 sys 体系 · BabyLog 链 C）", description = "读取 / 整条覆盖当前 sys 账号的皮肤与明暗档位")
@RestController
@RequestMapping("/babylog/appearance-pref")
@SaCheckLogin(type = StpSysUtil.TYPE)
public class AdminAppearancePrefController {

    private final AppearancePrefService appearancePrefService;

    public AdminAppearancePrefController(AppearancePrefService appearancePrefService) {
        this.appearancePrefService = appearancePrefService;
    }

    @Operation(summary = "读取当前 sys 账号外观偏好（无行/脏值降级返回默认 A × SYSTEM，不落库）")
    @GetMapping
    public R<AppearancePrefVO> get() {
        return R.ok(appearancePrefService.get(currentUserId()));
    }

    @Operation(summary = "整条覆盖当前 sys 账号外观偏好（幂等 upsert；user_id 服务端盖章；两字段必填）")
    @PutMapping
    public R<AppearancePrefVO> save(@RequestBody(required = false) AppearancePrefSaveCmd cmd) {
        return R.ok(appearancePrefService.save(currentUserId(), cmd));
    }

    private static long currentUserId() {
        Long userId = LoginContext.getUserId();
        if (userId == null) {
            throw new ServiceException(GlobalErrorCode.UNAUTHORIZED);
        }
        return userId;
    }
}
