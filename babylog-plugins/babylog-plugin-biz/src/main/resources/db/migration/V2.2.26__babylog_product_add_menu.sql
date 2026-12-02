-- =============================================================
-- K16 · Q6：POST /babylog/product 按钮权限字符补登记（37 号 §十二-2 遗留）
--
-- 号段：V2.2.9 的 5010 内置产品库树下已有 5011/5012/5013（查询/编辑/移除），
--       全仓 SQL grep 复核 5014~5019 零命中 ⇒ 本批用 5014。
--       （V2.2.25 注释「5010~5052 已占用」是概括笔误，实际占用为离散段
--        5010~5013 / 5020~5022 / 5030~5035 / 5040~5042 / 5050~5052 /
--        5060~5064 / 5070~5072。）
-- 权限字符逐字对齐 AdminProductController#create 的
--       @SaCheckPermission("babylog:product:add")，以及
--       AdminControllerPermissionContractTest.EXPECTED_PERMS 的登记值。
-- body 用 INSERT IGNORE：与 V2.2.25 同款幂等重放口径（菜单行可能已被运维手工补过）。
-- super_admin 走通配权限，无需 sys_role_menu 授权数据（V2.2.9 先例）。
-- 边界：只 INSERT sys_menu 一行；不碰 19 张 SyncTable、不新增应用版本号、
--       不动 bl_products 数据、不改任何既有迁移（checksum 锁死）。
-- =============================================================

INSERT IGNORE INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, perms, icon, sort, visible, status, create_by, create_time, deleted) VALUES
    (5014, 5010, '产品新增', 'F', '', '', 'babylog:product:add', '', 4, 0, 0, 1, NOW(), 0);
