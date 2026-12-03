package com.babylog.biz.appearance.service;

import com.babylog.biz.appearance.dto.AppearancePrefSaveCmd;
import com.babylog.biz.appearance.support.AppearanceMode;
import com.babylog.biz.appearance.support.AppearanceSkin;
import com.babylog.biz.appearance.vo.AppearancePrefVO;
import com.babylog.biz.entity.BlAppearancePref;
import com.babylog.biz.mapper.BlAppearancePrefMapper;
import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * 外观偏好服务（链 C 首节点，契约 {@code 40} 号 §五 / §六 / §3.3）。
 *
 * <p><b>服务端专用表 / 单账号</b>：{@code bl_appearance_pref} 不进 {@code SyncTable}、
 * 不参与 {@code /sync/changes} 与 {@code /sync/push}、零 outbox、零 {@code bl_notice}。
 * 与 E2 先例 {@code ExpenseService} 的<b>唯一实质差异</b>：读侧只按当前
 * {@code user_id} 单账号（{@code 40} 号 ②），<b>不走 visibleUserIds 家庭可见</b>，
 * 一个账号至多一行（DDL {@code UNIQUE(user_id)}），故本服务不注入
 * {@code SyncAccessScopeResolver}。
 *
 * <p><b>盖章</b>：{@code user_id} 恒由 Controller 从 app-user 裸 token 解析后传入，
 * 入参 {@link AppearancePrefSaveCmd} 连该字段都不暴露；insert 与 overwrite 都
 * 只用这个 userId，客户端无法改他人偏好（{@code 40} 号 §5.2）。
 *
 * <p><b>冲突 = 最后写入胜</b>（{@code 40} 号 §6.2）：PUT 直接整条覆盖两字段，
 * 无 version 乐观锁、不比较客户端时间戳、不发通知；{@code update_time} 仅审计。
 *
 * <p><b>Upsert 不靠影响行数判存在</b>：MySQL 幂等重复 PUT（值未变）时 UPDATE
 * 影响行数可能为 0，若据此判「无行」再 insert 会撞 {@code UNIQUE(user_id)}。
 * 故先 {@code selectAnyByUserId}（含软删行）判定存在，再分支 insert / overwrite；
 * overwrite 复位 {@code deleted = 0}（{@code 40} 号 §4.1 软删行拉回）。
 */
@Service
public class AppearancePrefService {

    private final BlAppearancePrefMapper mapper;

    public AppearancePrefService(BlAppearancePrefMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * GET 读：只查当前账号一行（{@code user_id = ? AND deleted = 0}）。
     *
     * <p>无行 → 返回默认 A × SYSTEM 且<b>不落库</b>（{@code 40} 号 §5.1 惰性）；
     * 库中出现未知枚举脏值 → 逐字段降级到默认，永不返回未知值 / null
     * （{@code 40} 号 §5.1 防御性降级 / §6.3）。
     */
    public AppearancePrefVO get(long userId) {
        BlAppearancePref row = mapper.selectVisibleByUserId(userId);
        if (row == null) {
            return AppearancePrefVO.defaults();
        }
        String skin = AppearanceSkin.isValid(row.getSkin()) ? row.getSkin() : AppearanceSkin.DEFAULT;
        String mode = AppearanceMode.isValid(row.getAppearanceMode())
                ? row.getAppearanceMode() : AppearanceMode.DEFAULT;
        return new AppearancePrefVO(skin, mode);
    }

    /**
     * PUT 写：幂等 upsert，整条覆盖两字段并复位软删。
     *
     * <p>两字段必填、大小写敏感、非法枚举 → {@code 1001}（{@code 40} 号 §5.2 / §5.3）；
     * 响应返回覆盖后的完整两字段，供客户端对齐本地缓存。
     */
    @Transactional(rollbackFor = Exception.class)
    public AppearancePrefVO save(long userId, AppearancePrefSaveCmd cmd) {
        if (cmd == null) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        String skin = AppearanceSkin.requireValid(cmd.getSkin());
        String mode = AppearanceMode.requireValid(cmd.getAppearanceMode());

        BlAppearancePref existing = mapper.selectAnyByUserId(userId);
        if (existing == null) {
            BlAppearancePref row = new BlAppearancePref();
            row.setUserId(userId);            // 盖章：客户端绝不传
            row.setSkin(skin);
            row.setAppearanceMode(mode);
            row.setDeleted(0);               // 显式起始态；BaseDO 逻辑删除字段亦会 fill
            mapper.insert(row);
        } else {
            // 整条覆盖两字段 + 复位 deleted = 0（不经同步链路，不手写 version）
            mapper.overwriteById(existing.getId(), skin, mode, userId, LocalDateTime.now());
        }
        return new AppearancePrefVO(skin, mode);
    }
}
