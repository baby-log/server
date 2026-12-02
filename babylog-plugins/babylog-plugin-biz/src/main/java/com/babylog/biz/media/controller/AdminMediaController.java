package com.babylog.biz.media.controller;

import cn.dev33.satoken.annotation.SaCheckLogin;
import cn.dev33.satoken.annotation.SaCheckPermission;
import com.babylog.biz.media.dto.MediaQuotaAdjustCmd;
import com.babylog.biz.media.service.MediaMigrationService;
import com.babylog.biz.media.service.MediaQuotaService;
import com.babylog.biz.media.service.MediaRetentionService;
import com.babylog.biz.media.storage.MediaStorageRouter;
import com.babylog.biz.media.vo.MediaMigrateVO;
import com.babylog.biz.media.vo.MediaQuotaVO;
import com.babylog.biz.media.vo.MediaRetentionVO;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import com.babylog.common.core.result.R;
import com.babylog.starter.auth.account.StpSysUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;

/**
 * 管理端媒体运维端点（K2 / M69）。
 *
 * <p>与既有管理端 controller 同口径：路径 {@code /babylog/**}（项目惯例无 {@code /admin} 前缀）、
 * sys-admin 体系鉴权，类级 {@code @SaCheckLogin(type = StpSysUtil.TYPE)} 满足 P0 ArchUnit A11。
 *
 * <p><b>K15 / M83 修订（服务端遗留 #1 / #2 收口）</b>：K3 时因「只改五仓」红线，本类未登记
 * 方法级 {@code @SaCheckPermission}，而 ui 侧 {@code mediaQuota/index.vue} 早已挂
 * {@code babylog:media:list} / {@code babylog:media:adjust} 两个按钮权限 —— 形成
 * 「按钮显隐已控、接口鉴权未校验」的两张皮。本节点补齐：<br>
 * ① 菜单 SQL 行：{@code V2.2.25__babylog_media_menu.sql}（5070 C / 5071 F / 5072 F）；<br>
 * ② 方法级权限字符：本类全部 handler 只复用 ui 已登记的 2 个字符，不新增第三个；<br>
 * ③ 独立契约测试 {@code MediaAdminPermissionContractTest} 锁「菜单 perms ↔ 注解逐字一致」。<br>
 * 语义变化（如实登记）：非 super_admin 的 sys 角色此后需被授予这两个菜单权限方可调用，
 * 与 ui 按钮显隐对齐；super_admin 走通配权限不受影响。
 *
 * <p><b>#2 鉴权张力（服务端侧就位）</b>：新增 sys 体系 {@code GET /quota} 只读端点，
 * 让 {@code babylog:media:list} 有真实 handler 归属；App 端点
 * {@code GET /app/babylog/media/quota} 一行不改（四端依赖）。ui 把读 URL 从 app 前缀
 * 切到管理端前缀属 K16 范围（本节点不碰 ui）。读走 {@code MediaQuotaService.peek()}，
 * <b>绝不惰性建行</b>，避免 sys 登录态的 userId 写进 {@code bl_media_quota.user_id}
 * 污染 App 侧 {@code visibleUserIds} 归属语义。
 *
 * <p>淘汰 / 迁移是<b>运维显式触发</b>，不经 xxl-job 调度；xxl-job 执行器与任务启停交龙哥。
 */
@Tag(name = "BabyLog 媒体运维（管理端）", description = "配额调整 / 淘汰诊断 / 手动迁移 / 后端注册")
@RestController
@RequestMapping("/babylog/media")
@SaCheckLogin(type = StpSysUtil.TYPE)
public class AdminMediaController {

    private final MediaQuotaService quotaService;
    private final MediaRetentionService retentionService;
    private final MediaMigrationService migrationService;
    private final MediaStorageRouter router;

    public AdminMediaController(MediaQuotaService quotaService,
                                MediaRetentionService retentionService,
                                MediaMigrationService migrationService,
                                MediaStorageRouter router) {
        this.quotaService = quotaService;
        this.retentionService = retentionService;
        this.migrationService = migrationService;
        this.router = router;
    }

    @Operation(summary = "读宝宝媒体容量配额（管理端 sys 体系；与 App 端点 #7 同 VO、只读不建行）")
    @GetMapping("/quota")
    @SaCheckPermission(value = "babylog:media:list", type = StpSysUtil.TYPE)
    public R<MediaQuotaVO> quota(@RequestParam("childId") Long childId) {
        if (childId == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return R.ok(quotaService.peek(childId));
    }

    @Operation(summary = "动态调整宝宝媒体容量（只写 adjustedBytes，initialBytes 不改写）")
    @PutMapping("/quota")
    @SaCheckPermission(value = "babylog:media:adjust", type = StpSysUtil.TYPE)
    public R<MediaQuotaVO> adjust(@RequestBody MediaQuotaAdjustCmd cmd) {
        if (cmd == null || cmd.getChildId() == null || cmd.getOwnerUserId() == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return R.ok(quotaService.adjust(cmd.getChildId(), cmd.getOwnerUserId(), cmd.getAdjustedBytes()));
    }

    @Operation(summary = "手动触发一次淘汰（与 xxl-job 同一实现；不启调度器）")
    @PostMapping("/retention/run")
    @SaCheckPermission(value = "babylog:media:adjust", type = StpSysUtil.TYPE)
    public R<MediaRetentionVO> runRetention() {
        return R.ok(retentionService.run());
    }

    @Operation(summary = "存量对象手动迁移（配置变更只对新写入生效，存量走本工具）")
    @PostMapping("/migrate")
    @SaCheckPermission(value = "babylog:media:adjust", type = StpSysUtil.TYPE)
    public R<MediaMigrateVO> migrate(@RequestParam("from") String from,
                                     @RequestParam("to") String to,
                                     @RequestParam(value = "limit", defaultValue = "0") int limit) {
        return R.ok(migrationService.migrate(from, to, limit));
    }

    @Operation(summary = "已注册的存储后端标识（诊断：local / cos / oss）")
    @GetMapping("/backends")
    @SaCheckPermission(value = "babylog:media:list", type = StpSysUtil.TYPE)
    public R<Set<String>> backends() {
        return R.ok(router.registeredBackends());
    }
}
