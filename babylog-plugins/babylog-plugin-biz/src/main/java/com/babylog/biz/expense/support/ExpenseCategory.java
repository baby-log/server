package com.babylog.biz.expense.support;

/**
 * R4 费用品类（12 值枚举，K15 / M83，契约 {@code 37} 号 §四 Q8-1 定稿）。
 *
 * <p><b>与产品分类同名但语义不同</b>：前 4 值 {@code FORMULA/SUPPLEMENT/MEDICINE/DIAPER}
 * 与 {@code bl_products.category} 字面相同，但那是「产品档案分类」，这里是「费用分类」。
 * 禁止共用任何具象化逻辑（禁止把本枚举喂给产品档案的校验/展示/回退链）。
 *
 * <p>中文标签六端统一：奶粉 / 补剂 / 药品 / 纸尿裤 / 辅食 / 洗护 / 衣物 / 玩具 /
 * 器具 / 医疗 / 服务 / 其他。费用分类清单本身由本枚举锁定，服务端按
 * {@link #isValid(String)} 做入口校验，非法或为空抛 {@code 8481}。
 *
 * <p>DDL 侧 {@code category VARCHAR(32) NOT NULL} 不建 DB 约束（枚举属应用层校验，
 * 与 {@code bl_products.category} 同款），新增品类须改本枚举 + 六端中文标签，
 * 不靠迁移偷偷放宽。
 */
public enum ExpenseCategory {

    FORMULA("奶粉"),
    SUPPLEMENT("补剂"),
    MEDICINE("药品"),
    DIAPER("纸尿裤"),
    FOOD("辅食"),
    CARE("洗护"),
    CLOTHING("衣物"),
    TOY("玩具"),
    GEAR("器具"),
    MEDICAL_SERVICE("医疗"),
    SERVICE("服务"),
    OTHER("其他");

    private final String label;

    ExpenseCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** 严格按枚举名匹配（大写、去首尾空白），不做大小写折叠——与产品分类校验同款 */
    public static boolean isValid(String value) {
        if (value == null) {
            return false;
        }
        String key = value.trim();
        for (ExpenseCategory category : values()) {
            if (category.name().equals(key)) {
                return true;
            }
        }
        return false;
    }

    /** 归一化为去空白后的枚举名；调用前应先用 {@link #isValid(String)} 校验 */
    public static String normalize(String value) {
        return value == null ? null : value.trim();
    }
}
