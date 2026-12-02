package com.babylog.biz.expense.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.regex.Pattern;

/**
 * R4 金额 JSON 字符串 ↔ DECIMAL(10,2) 纯函数转换（K15 / M83，契约 {@code 37} 号 §五 Q9）。
 *
 * <p><b>为什么单独一层</b>：全局 {@code JsonAutoConfiguration} 只开了
 * {@code WriteLongAsString}（Long→字符串），<b>不覆盖 BigDecimal</b>；若让 VO/DTO 直接用
 * BigDecimal 承接，fastjson2 默认输出 JSON number（{@code "amount": 12.5}），
 * 直接违反 Q9「金额一律字符串」。故 JSON 边界层用 {@link String} 承载，
 * 由本类做显式双向转换——这正是 {@code 37} §五「金额字符串化须各端显式处理、
 * 禁止有的端发数字有的端发字符串」的服务端落地。
 *
 * <p><b>定稿口径</b>：
 * <ul>
 *   <li>JSON 里 {@code amount}/{@code quantity}/{@code unitPrice} 恒为带引号字符串，
 *       如 {@code "12.50"}；null 键缺省（全局 NON_NULL）。</li>
 *   <li>DDL 是 {@code DECIMAL(10,2)}：整数位最多 8 位，最大 {@code 99999999.99}，
 *       <b>全业务表首次定点小数</b>，绝不照抄 {@code VISIT.cost} 的 Double。</li>
 *   <li>入口严格定点校验：{@code /^\d{1,8}(\.\d{1,2})?$/}（非负、1~8 位整数、
 *       最多 2 位小数、禁科学计数法/负号/NaN/Infinity），与 Mini/TV 端
 *       {@code /^\d+(\.\d{1,2})?$/} 同款心智。</li>
 *   <li>落库/出站在 {@link #SCALE} 上 {@code ROUND_HALF_UP} 到 2 位，
 *       {@code toPlainString()} 序列化（禁科学计数法），保证 DB 精度 2 位、无浮点尾差。</li>
 * </ul>
 *
 * <p>本类是<b>纯函数</b>：不认识错误码、不抛业务异常。{@link #parse(String)} 返回
 * {@code null} 表示「非法字符串」，由 Service 层统一抛 {@code 8482}
 * （{@code EXPENSE_AMOUNT_INVALID}）；这样校验规则可独立单测，也不把 biz-api 依赖
 * 拽进 support 包。
 */
public final class ExpenseMoney {

    /** DECIMAL(10,2) 的小数位 */
    public static final int SCALE = 2;

    /** DECIMAL(10,2) 上限：8 位整数 + 2 位小数 */
    public static final BigDecimal MAX = new BigDecimal("99999999.99");

    /** 非负、1~8 位整数、可选 1~2 位小数；禁负号 / 科学计数 / 多余小数位 */
    private static final Pattern FORMAT = Pattern.compile("^\\d{1,8}(\\.\\d{1,2})?$");

    private ExpenseMoney() {
    }

    /**
     * JSON 字符串 → 落库 BigDecimal（已 setScale 到 2 位、ROUND_HALF_UP）。
     *
     * @return 合法返回非 null；{@code null}/空白/格式非法/超 DECIMAL(10,2) 范围返回 {@code null}
     */
    public static BigDecimal parse(String raw) {
        if (raw == null) {
            return null;
        }
        String text = raw.trim();
        if (!FORMAT.matcher(text).matches()) {
            return null;
        }
        BigDecimal value = new BigDecimal(text).setScale(SCALE, RoundingMode.HALF_UP);
        // 8 位整数 + 2 位小数的上限再兜一层（正则已挡 9 位整数，这里防超大尾数/边界漂移）
        return value.compareTo(MAX) > 0 ? null : value;
    }

    /** {@link #parse(String)} 的布尔版，供 Service 层做「可空字段：给了就必须合法」的判断 */
    public static boolean isValid(String raw) {
        return parse(raw) != null;
    }

    /**
     * 落库 BigDecimal → JSON 字符串（{@code toPlainString()}，恒 2 位小数、无科学计数法）。
     *
     * @return {@code null} 入参返回 {@code null}（null 键缺省，VO 不输出该键）
     */
    public static String format(BigDecimal value) {
        return value == null ? null
                : value.setScale(SCALE, RoundingMode.HALF_UP).toPlainString();
    }
}
