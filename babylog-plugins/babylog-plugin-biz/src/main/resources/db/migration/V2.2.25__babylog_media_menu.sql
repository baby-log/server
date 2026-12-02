-- =============================================================
-- M83 · K15 服务端遗留 #1：媒体容量配额菜单权限三处配套（server 侧补齐）
--
-- 号段：5000 一级目录（V2.2.9）；5010~5052、5060~5064 已占用；
--       本批用 5070~5072（写前全仓 SQL grep 复核 5070 段 0 命中）。
-- 权限字符逐字对齐 ui 侧 apps/admin/src/views/babylog/mediaQuota/index.vue
--       已登记的 babylog:media:list（查询）/ babylog:media:adjust（调整），不新增第三个字符。
-- component 必须逐字 babylog/mediaQuota/index，否则 permission.ts 的 glob
--       装配退化 404（V2.2.15 先例）。
-- super_admin 走通配权限，无需 sys_role_menu 授权数据（V2.2.9 先例）。
-- visible = '0'（显示）：ui 页面 K3 已落地，本迁移只补 server 侧登记。
-- 边界：只 INSERT sys_menu；不碰 19 张 SyncTable、不新增应用版本号、
--       不重复 V2.2.24（bl_expenses 已占用该号且 checksum 锁死不可原地改）。
-- =============================================================

INSERT IGNORE INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, perms, icon, sort, visible, status, create_by, create_time, deleted) VALUES
    (5070, 5000, '媒体容量配额', 'C', 'media-quota', 'babylog/mediaQuota/index', 'babylog:media:list',   'list', 11, 0, 0, 1, NOW(), 0),
    (5071, 5070, '配额查询',     'F', '',            '',                        'babylog:media:list',   '',     1, 0, 0, 1, NOW(), 0),
    (5072, 5070, '配额调整',     'F', '',            '',                        'babylog:media:adjust', '',     2, 0, 0, 1, NOW(), 0);
