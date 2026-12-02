-- =============================================================
-- BabyLog 管理端费用页菜单解封（K16 第二批：ui 费用页落地）
--
-- 背景：V2.2.27 建费用菜单时 ui 的 views/babylog/expense/index.vue 尚未落地，
-- 5080（C 行）置 visible = '1' 隐藏，防止管理端导航点出 404 组件
-- （V2.2.9 注释同款）。本批 ui 已交付该页，component 串逐字为
-- 'babylog/expense/index'（permission.ts 的 import.meta.glob 装配），
-- 故翻回 '0'（可见）。5081（F 行「费用查询」）本就 visible = '0'，不动。
--
-- 迁移号说明：Flyway 版本号是全库全局序列，V2.2.26 / V2.2.27 已占；
-- V2.2.27 在 dev 库若已应用则 checksum 锁死、不能原地改，故翻牌走新号
-- V2.2.28（V2.2.10 解封先例）。test / prod 届时按序一次到位。
--
-- 边界：只 UPDATE sys_menu；不碰 19 张 SyncTable、不新增应用版本号、
--       不动 bl_expenses 数据、不新增权限字符（仍复用 babylog:admin:list）、
--       不改任何既有迁移（checksum 锁死）。
-- =============================================================

UPDATE sys_menu SET visible = '0' WHERE id = 5080 AND visible = '1' AND deleted = 0;
