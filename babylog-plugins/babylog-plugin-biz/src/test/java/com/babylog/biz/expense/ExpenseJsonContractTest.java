package com.babylog.biz.expense;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONWriter;
import com.babylog.biz.expense.dto.ExpenseSaveCmd;
import com.babylog.biz.expense.vo.ExpenseVO;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * R4 金额 JSON 字符串往返契约（K15 / M83，契约 {@code 37} 号 §五 Q9 / §十三-2）。
 *
 * <p>显式带上全局 {@code WriteLongAsString} 特性，模拟 {@code JsonAutoConfiguration}
 * 的 fastjson2 消息转换器。验证三件事：
 * <ul>
 *   <li>金额三字段 JSON 字面是<b>带引号字符串</b>（不是 number）；</li>
 *   <li>所有 Long（id/userId/purchasedAt）序列化为字符串；</li>
 *   <li>null 键缺省（quantity/unitPrice 为 null 不输出），反序列化回 String 无浮点尾差。</li>
 * </ul>
 *
 * <p>本测试刻意证明「金额字符串化」与「Long 字符串化」是两条独立规则：
 * {@code WriteLongAsString} <b>不覆盖</b> BigDecimal/金额，金额靠 VO 层用 {@link String}
 * 承接实现，不依赖任何序列化器特性兜底。
 */
class ExpenseJsonContractTest {

    private static String serialize(Object value) {
        return JSON.toJSONString(value, JSONWriter.Feature.WriteLongAsString);
    }

    @Test
    void amountIsQuotedStringAndLongsAreStrings() {
        ExpenseVO vo = new ExpenseVO();
        vo.setId(8800001L);
        vo.setUserId(1001L);
        vo.setChildId(7L);
        vo.setCategory("FORMULA");
        vo.setProductId(12L);
        vo.setAmount("12.50");
        vo.setQuantity("2");
        vo.setUnitPrice("6.25");
        vo.setPurchasedAt(1737001800000L);
        vo.setChannel("电商");
        vo.setMerchant("某商家");
        vo.setNote("两罐");

        String json = serialize(vo);

        // 金额三字段必须是带引号字符串（"12.50" 而非 12.50）
        assertThat(json).contains("\"amount\":\"12.50\"");
        assertThat(json).contains("\"quantity\":\"2\"");
        assertThat(json).contains("\"unitPrice\":\"6.25\"");
        // 反证：不能出现金额作为 JSON number 的形态
        assertThat(json).doesNotContain("\"amount\":12", "\"amount\":6", "\"unitPrice\":6");

        // 所有 Long 都是字符串
        assertThat(json).contains("\"id\":\"8800001\"");
        assertThat(json).contains("\"userId\":\"1001\"");
        assertThat(json).contains("\"childId\":\"7\"");
        assertThat(json).contains("\"productId\":\"12\"");
        assertThat(json).contains("\"purchasedAt\":\"1737001800000\"");
    }

    @Test
    void nullMoneyFieldsAreOmittedAndDeserializeBackToStrings() {
        ExpenseVO vo = new ExpenseVO();
        vo.setId(1L);
        vo.setCategory("OTHER");
        vo.setAmount("0.10");
        vo.setPurchasedAt(1737001800000L);
        // quantity / unitPrice / childId / productId 全部留 null

        String json = serialize(vo);
        // 全局 NON_NULL：null 键缺省
        assertThat(json).doesNotContain("quantity", "unitPrice", "childId", "productId", "brandSnapshot");
        assertThat(json).contains("\"amount\":\"0.10\"");

        // 反序列化回 DTO：金额仍是 String，Long 由字符串还原，绝无 0.1+0.2 浮点尾差
        String cmdJson = "{\"category\":\"DIAPER\",\"amount\":\"0.10\","
                + "\"quantity\":\"2\",\"unitPrice\":\"0.05\","
                + "\"purchasedAt\":\"1737001800000\",\"childId\":\"7\","
                + "\"note\":\"一包\"}";
        ExpenseSaveCmd cmd = JSON.parseObject(cmdJson, ExpenseSaveCmd.class);
        assertThat(cmd.getAmount()).isEqualTo("0.10");
        assertThat(cmd.getQuantity()).isEqualTo("2");
        assertThat(cmd.getUnitPrice()).isEqualTo("0.05");
        assertThat(cmd.getPurchasedAt()).isEqualTo(1737001800000L);
        assertThat(cmd.getChildId()).isEqualTo(7L);
        assertThat(cmd.getNote()).isEqualTo("一包");
    }

    @Test
    void childIdNullMeansFamilySharedAndIsOmitted() {
        ExpenseVO vo = new ExpenseVO();
        vo.setAmount("3.00");
        vo.setPurchasedAt(1737001800000L);
        // childId 不设 = NULL = 全家/共用（Q8-2）
        String json = serialize(vo);
        assertThat(json).doesNotContain("childId");
        assertThat(json).contains("\"amount\":\"3.00\"");
    }
}
