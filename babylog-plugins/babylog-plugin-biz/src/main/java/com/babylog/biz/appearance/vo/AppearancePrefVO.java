package com.babylog.biz.appearance.vo;

import com.babylog.biz.appearance.support.AppearanceMode;
import com.babylog.biz.appearance.support.AppearanceSkin;
import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 外观偏好出站 VO（链 C 首节点，契约 {@code 40} 号 §5.1 / §5.4）。
 *
 * <p><b>全项目最窄 REST 契约面</b>：仅 2 个封闭枚举字符串字段，恒有值。
 * 刻意不落 id / user_id / deleted / 审计四列 / version / server_updated_at：
 * <ul>
 *   <li>零 Long 字段 ⇒ 天然规避「JSON 里所有 Long 都是字符串」坑；</li>
 *   <li>零 boolean / TINYINT 字段 ⇒ 天然规避「TINYINT 只发 1/0」坑；</li>
 *   <li>零可空字段 ⇒ 天然规避全局 NON_NULL「null 键缺省」坑；</li>
 *   <li>零 DECIMAL / BigDecimal ⇒ 不涉金额字符串化。</li>
 * </ul>
 *
 * <p>GET 无行时返回 {@code new AppearancePrefVO("A", "SYSTEM")} 且不落库；
 * 服务端 GET 脏值同样降级到该默认（{@code 40} 号 §6.3 防御性降级）。
 */
@Data
public class AppearancePrefVO implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 皮肤枚举 A / B / C；默认 A */
    private String skin;

    /** 明暗枚举 SYSTEM / LIGHT / DARK / NIGHT；默认 SYSTEM 跟随系统 */
    private String appearanceMode;

    public AppearancePrefVO() {
    }

    public AppearancePrefVO(String skin, String appearanceMode) {
        this.skin = skin;
        this.appearanceMode = appearanceMode;
    }

    /** 首次启动 / 未登录 / 无行 / 脏值降级 / 网络失败 的统一兜底 A × SYSTEM（{@code 40} 号 §6.1） */
    public static AppearancePrefVO defaults() {
        return new AppearancePrefVO(AppearanceSkin.DEFAULT, AppearanceMode.DEFAULT);
    }
}
