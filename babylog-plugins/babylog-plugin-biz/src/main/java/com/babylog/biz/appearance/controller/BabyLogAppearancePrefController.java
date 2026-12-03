package com.babylog.biz.appearance.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import com.babylog.biz.appearance.dto.AppearancePrefSaveCmd;
import com.babylog.biz.appearance.service.AppearancePrefService;
import com.babylog.biz.appearance.vo.AppearancePrefVO;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.result.R;
import com.babylog.starter.auth.account.StpAppUtil;
import com.babylog.starter.core.context.LoginContext;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * App 端外观偏好 REST 端点（链 C 首节点，契约 {@code 40} 号 §五）。
 *
 * <p><b>鉴权</b>：类级 {@code @SaCheckLogin(type = StpAppUtil.TYPE)}、裸 token
 * {@code Authorization: <裸值>}（无 Bearer），userId 恒从 {@link LoginContext} 取，
 * 客户端绝不传 user_id。类级鉴权同时满足 P0 ArchUnit A11 的鉴权信号，
 * 且不新增 {@code @SaCheckPermission} 权限字符（用户自服务、非管理端菜单项 ⇒
 * 无需菜单行 SQL，规避 {@code 37} §十二-2 遗留面）。
 *
 * <p><b>路径不带尾斜杠</b>：{@code /app/babylog/appearance-pref}
 * （{@code 40} 号 §5.3 「1004 带尾斜杠坑」照带）；六端拼 URL 严禁尾斜杠。
 *
 * <p><b>端点</b>（仅 GET + PUT 两方法，无 DELETE / 无分页 / 无列表，{@code 40} 号 §3.3）：
 * <ul>
 *   <li>{@code GET /app/babylog/appearance-pref} 读当前账号偏好；无行返回默认 A × SYSTEM 且不落库</li>
 *   <li>{@code PUT /app/babylog/appearance-pref} 整条覆盖两字段（幂等 upsert，服务端盖章）</li>
 * </ul>
 * 返回信封统一 {@link R}；错误码只复用全局 {@code 1001}（参数非法）/ {@code 1002}（未认证）。
 */
@Tag(name = "App 外观偏好（BabyLog 链 C）", description = "读取 / 整条覆盖当前账号的皮肤与明暗档位")
@RestController
@RequestMapping("/app/babylog/appearance-pref")
@SaCheckLogin(type = StpAppUtil.TYPE)
public class BabyLogAppearancePrefController {

    private final AppearancePrefService appearancePrefService;

    public BabyLogAppearancePrefController(AppearancePrefService appearancePrefService) {
        this.appearancePrefService = appearancePrefService;
    }

    @Operation(summary = "读取当前账号外观偏好（无行/脏值降级返回默认 A × SYSTEM，不落库）")
    @GetMapping
    public R<AppearancePrefVO> get() {
        return R.ok(appearancePrefService.get(currentUserId()));
    }

    @Operation(summary = "整条覆盖当前账号外观偏好（幂等 upsert；user_id 服务端盖章；两字段必填）")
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
