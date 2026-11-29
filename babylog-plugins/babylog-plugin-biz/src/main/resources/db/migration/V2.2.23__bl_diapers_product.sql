-- ============================================================
-- 大小便记录关联纸尿裤产品（V2.2.23，34 号规划 §十 终裁 · R2）
--
-- 口径：
-- 1. 只加三件套 product_id / brand_snapshot / spec_snapshot，与 bl_feedings、
--    bl_medications 的同名列逐字对齐（列类型/长度照抄 V2.2.4 建表定义）。
--    终裁 §10.2 明确去掉可选的 size_snapshot：尺寸/型号通过 productId 反查
--    产品档案或带在 spec_snapshot 文本里。
-- 2. 三列一律 NULL 可空（C3）：老版本 App 的 diapers 载荷缺键按 null 写入，
--    不撞 NOT NULL，无需登记 SyncSpec.preserveOnAbsentProperties。
-- 3. 不新增同步表（19 张契约锁不动）；不改 SyncTable / SyncSpec / K10ContractLockTest。
--    实体加字段后 SyncEntityMeta 沿继承链反射，自动纳入上行 payloadProperties
--    与下行 pullProperties。
-- 4. productId 是 Long，JSON 里按全局口径序列化为字符串（照抄 bl_feedings
--    的 productId 写法）；null 键缺省、容忍缺键。
-- ============================================================

ALTER TABLE `bl_diapers`
    ADD COLUMN `product_id`     BIGINT(20)   DEFAULT NULL COMMENT '产品档案 id（bl_products.id）',
    ADD COLUMN `brand_snapshot` VARCHAR(100) DEFAULT NULL COMMENT '品牌快照',
    ADD COLUMN `spec_snapshot`  VARCHAR(100) DEFAULT NULL COMMENT '规格快照';
