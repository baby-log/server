-- ============================================================
-- 产品档案扩展：型号 / 尺寸（V2.2.22，34 号规划 §十 终裁 · R3）
--
-- 口径：
-- 1. 两列一律 NULL 可空（C3）：老版本 App 的 products 载荷缺 model/size 键时，
--    按 null 写入不撞 NOT NULL，整条 8342 不拒收；因此无需登记
--    SyncViewRegistry.SyncSpec 的 preserveOnAbsentProperties。
--    展示层 model 空回退 name、size 空回退 spec（§10.3）。
-- 2. 不新增同步表（19 张契约锁不动）；不改 SyncTable / SyncSpec / K10ContractLockTest。
--    实体加字段后 SyncEntityMeta 沿继承链反射，自动纳入上行 payloadProperties
--    与下行 pullProperties（含 base 通道内置产品下发）。
-- 3. 内置 5 款纸尿裤（id 26~30，来自 V2.2.8 seed，绝不编辑该旧迁移）回填：
--    brand 在 seed 中已就位，本次只补 model/size 两个新列；型号取原 name
--    （系列名），尺寸取原 spec 的尺寸段（5 条均为 NB）。只 UPDATE 这 5 条，
--    不新增任何 id（C6：内置数据只能走迁移，不开放管理端 POST）。
-- 4. 这 5 行的 server_updated_at 由列 ON UPDATE CURRENT_TIMESTAMP(3) 自动
--    前进，App 端 base 通道按 since 游标即可增量拉到本次回填。
-- ============================================================

ALTER TABLE `bl_products`
    ADD COLUMN `model` VARCHAR(100) NULL COMMENT '型号/系列',
    ADD COLUMN `size`  VARCHAR(32)  NULL COMMENT '尺寸：NB/S/M/L/XL/XXL/均码';

-- 内置纸尿裤 id 26~30：花王 / 帮宝适 / 大王 / 好奇 / 露安适
UPDATE `bl_products` SET `model` = '妙而舒',   `size` = 'NB' WHERE `id` = 26 AND `is_builtin` = 1;
UPDATE `bl_products` SET `model` = '一级帮',   `size` = 'NB' WHERE `id` = 27 AND `is_builtin` = 1;
UPDATE `bl_products` SET `model` = '光羽',     `size` = 'NB' WHERE `id` = 28 AND `is_builtin` = 1;
UPDATE `bl_products` SET `model` = '金装',     `size` = 'NB' WHERE `id` = 29 AND `is_builtin` = 1;
UPDATE `bl_products` SET `model` = '日夜组合', `size` = 'NB' WHERE `id` = 30 AND `is_builtin` = 1;
