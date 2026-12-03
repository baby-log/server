package com.babylog.biz.appearance.support;

import com.babylog.common.core.enums.error.GlobalErrorCode;
import com.babylog.common.core.exception.ServiceException;

/**
 * 皮肤枚举（链 C 首节点，契约 {@code 40} 号 §7.1 三皮肤 A/B/C）。
 *
 * <p>封闭枚举、大小写敏感（只收大写）；{@link #DEFAULT} = A（{@code 40} 号 §6.1）。
 * 非法值在写侧抛 {@link GlobalErrorCode#PARAM_INVALID}（1001），读侧脏值由 Service
 * 降级为 {@link #DEFAULT}，各端解析同样白名单回落（{@code 40} 号 §6.3）。
 */
public enum AppearanceSkin {
    A, B, C;

    public static final String DEFAULT = "A";

    public static boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        for (AppearanceSkin skin : values()) {
            if (skin.name().equals(value)) {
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
