package com.babylog.biz.appearance.dto;

import lombok.Data;

import java.io.Serial;
import java.io.Serializable;

/**
 * 外观偏好 PUT 入参（链 C 首节点，契约 {@code 40} 号 §5.2）。
 *
 * <p><b>user_id 绝不入参</b>：归属恒由服务端按 app-user 裸 token 盖章
 * （{@code LoginContext.getUserId()}），本 Cmd 连字段都不暴露，从源头杜绝
 * 客户端伪造 / 越权改他人偏好（{@code V2.2.18:9-10} 教训）。
 * 请求体里若夹带 userId / id / deleted 一律忽略、不信任、不回显
 * （{@code 40} 号 §5.2 盖章；Java 反序列化对未声明字段天然忽略）。
 *
 * <p><b>全量替换语义</b>：两字段均必填，缺任一 / 空 / 非法枚举 / 小写 → 1001
 * （{@code 40} 号 §5.2 / §5.3）；PUT 幂等，同一请求体重复 PUT 结果一致。
 *
 * <p><b>前向兼容</b>：未知字段忽略（不 1001）；未知枚举值才 1001
 * （{@code 40} 号 §6.3，保证未来加档位时老服务端不炸新客户端）。
 */
@Data
public class AppearancePrefSaveCmd implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    /** 皮肤枚举 A / B / C；必填、大小写敏感 */
    private String skin;

    /** 明暗枚举 SYSTEM / LIGHT / DARK / NIGHT；必填、大小写敏感 */
    private String appearanceMode;
}
