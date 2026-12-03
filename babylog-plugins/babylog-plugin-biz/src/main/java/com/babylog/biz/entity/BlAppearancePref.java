package com.babylog.biz.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.babylog.starter.mybatis.domain.BaseDO;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.io.Serial;

/**
 * 链 C 首节点 · 外观偏好（服务端专用表，第 7 个；契约 {@code 40} 号 §四）。
 *
 * <p>本表<b>不进 SyncTable 枚举、不参与 /sync/changes、不参与 /sync/push</b>，
 * 与 bl_expenses / bl_kb_faq / bl_ai_quota / bl_notice / bl_media 六个专用表先例同口径。
 * 表名注解值以 bl_ 前缀开头（ArchUnit A8 白名单 biz → bl_）。
 *
 * <p>与 E2 先例 bl_expenses 的<b>唯一实质差异</b>（{@code 40} 号 §3.3）：
 * 读侧只按当前 user_id <b>单账号</b>（不走家庭可见），一个账号至多一行
 * ⇒ DDL 有 UNIQUE(user_id)、PUT 是幂等 upsert、端点仅 GET + PUT。
 *
 * <p>没有 version / server_updated_at 同步四件套；审计四列与 deleted 软删由
 * {@link BaseDO} 承接。主键是雪花 ID，禁自增。
 *
 * <p><b>user_id 恒由服务端按 app-user 裸 token 盖章</b>，客户端绝不传
 * （{@code V2.2.18:9-10} 教训：漏写落 DEFAULT 0 拉不到）。入参 Cmd 连该字段都不暴露。
 *
 * <p>skin / appearanceMode 均为封闭枚举字符串（见 appearance.support 下两个枚举），
 * 默认值 A 与 SYSTEM；全表零 Long 下发、零布尔、零金额，是 {@code 40} 号 §5.4
 * 「全项目最窄 REST 契约面」。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("bl_appearance_pref")
public class BlAppearancePref extends BaseDO {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 归属用户 id（服务端盖章；读侧只按当前 user_id 单账号，UNIQUE 保证至多一行） */
    private Long userId;

    /** 皮肤枚举 A / B / C；DDL 默认 'A'（{@code 40} 号 §6.1） */
    private String skin;

    /** 明暗枚举 SYSTEM / LIGHT / DARK / NIGHT；DDL 默认 'SYSTEM' 跟随系统（{@code 40} 号 §6.1） */
    private String appearanceMode;
}
