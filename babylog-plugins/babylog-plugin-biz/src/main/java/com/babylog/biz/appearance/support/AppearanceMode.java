package com.babylog.biz.appearance.support;

import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;

/**
 * 明暗档位枚举（链 C 首节点，契约 {@code 40} 号 §7.1 四档）。
 *
 * <p>封闭枚举、大小写敏感（只收大写）；{@link #DEFAULT} = SYSTEM 跟随系统
 * （{@code 40} 号 §6.1）。SYSTEM 不是独立 token 套，由端侧系统外观裁决产出
 * light / dark 后套用对应皮肤的 token 套（{@code 40} 号 §7.1 / §八）。
 *
 * <p>非法值在写侧抛 {@link GlobalErrorCode#PARAM_INVALID}（1001），读侧脏值由 Service
 * 降级为 {@link #DEFAULT}，各端解析同样白名单回落（{@code 40} 号 §6.3）。
 */
public enum AppearanceMode {
    SYSTEM, LIGHT, DARK, NIGHT;

    public static final String DEFAULT = "SYSTEM";

    public static boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        for (AppearanceMode mode : values()) {
            if (mode.name().equals(value)) {
                return true;
            }
        }
        return false;
    }

    /** 写侧校验：空 / 非法 / 小写一律 1001（不静默吞、不降级） */
    public static String requireValid(String value) {
        if (!isValid(value)) {
            throw new ServiceException(GlobalErrorCode.PARAM_INVALID);
        }
        return value;
    }
}
