package com.babylog.biz.expense;

import com.babylog.biz.expense.support.ExpenseMoney;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * R4 金额 Q9 契约单测（K15 / M83，契约 {@code 37} 号 §五）。
 *
 * <p>纯函数层：JSON 字符串 ↔ {@code DECIMAL(10,2)} BigDecimal，验证
 * 「金额一律字符串」「落库定点小数、2 位、无浮点尾差」「严格入口校验」。
 * DB 真库精度另见 {@code ExpenseH2PrecisionTest}。
 */
class ExpenseMoneyTest {

    @Test
    void parseAndFormatRoundTripKeepsTwoDecimalPlaces() {
        assertThat(ExpenseMoney.parse("12.50")).isEqualByComparingTo(new BigDecimal("12.50"));
        assertThat(ExpenseMoney.parse("12.50").scale()).isEqualTo(2);
        assertThat(ExpenseMoney.format(ExpenseMoney.parse("12.50"))).isEqualTo("12.50");

        // 1 位小数补齐到 2 位、0 补齐到 0.00
        assertThat(ExpenseMoney.format(ExpenseMoney.parse("12.5"))).isEqualTo("12.50");
        assertThat(ExpenseMoney.format(ExpenseMoney.parse("0"))).isEqualTo("0.00");
        assertThat(ExpenseMoney.format(ExpenseMoney.parse("0.1"))).isEqualTo("0.10");
    }

    @Test
    void noFloatTailDifference() {
        // 全程 BigDecimal/字符串，绝不经过 double：0.1 + 0.2 == 0.30，无 0.30000000000000004
        BigDecimal sum = ExpenseMoney.parse("0.1").add(ExpenseMoney.parse("0.2"));
        assertThat(ExpenseMoney.format(sum)).isEqualTo("0.30");

        // toPlainString 禁科学计数法：大额也输出普通十进制字符串
        String big = ExpenseMoney.format(ExpenseMoney.parse("99999999.99"));
        assertThat(big).isEqualTo("99999999.99");
        assertThat(big).doesNotContain("E", "e+");
    }

    @Test
    void decimall0x2UpperBound() {
        // DECIMAL(10,2)：8 位整数 + 2 位小数；上限恰好可取
        assertThat(ExpenseMoney.parse("99999999.99")).isNotNull();
        // 9 位整数 / 超上限 → 非法
        assertThat(ExpenseMoney.parse("100000000")).isNull();
        assertThat(ExpenseMoney.parse("100000000.00")).isNull();
    }

    @Test
    void rejectsNonDecimalOrMalformedStrings() {
        // 空 / 空白 / null
        assertThat(ExpenseMoney.parse(null)).isNull();
        assertThat(ExpenseMoney.parse("")).isNull();
        assertThat(ExpenseMoney.parse("   ")).isNull();
        // 负值 / 超出 2 位小数 / 科学计数法 / 非数字 / NaN / Infinity
        assertThat(ExpenseMoney.parse("-1")).isNull();
        assertThat(ExpenseMoney.parse("12.345")).isNull();
        assertThat(ExpenseMoney.parse("1e3")).isNull();
        assertThat(ExpenseMoney.parse("abc")).isNull();
        assertThat(ExpenseMoney.parse("NaN")).isNull();
        assertThat(ExpenseMoney.parse("Infinity")).isNull();
        assertThat(ExpenseMoney.isValid("12.50")).isTrue();
        assertThat(ExpenseMoney.isValid("12.345")).isFalse();
    }

    @Test
    void formatNullMeansNullKeyOmitted() {
        // 全局 NON_NULL：null 金额字段不输出键
        assertThat(ExpenseMoney.format(null)).isNull();
    }
}
