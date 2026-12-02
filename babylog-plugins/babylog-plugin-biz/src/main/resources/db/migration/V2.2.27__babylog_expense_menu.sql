-- =============================================================
-- K16 · 管理端费用记录只读页菜单补登记（37 号 §十二-2 遗留）
--
-- 号段：5000 一级目录（V2.2.9）；5010~5013 / 5020~5022 / 5030~5035 /
--       5040~5042 / 5050~5052 / 5060~5064 / 5070~5072 已占用，
--       5014 由 V2.2.26（Q6 产品新增按钮）占用；
--       全仓 SQL grep 复核 5080~5089 零命中 ⇒ 本批用 5080 / 5081。
--
-- 权限字符：复用 V2.2.15 运营只读页的 babylog:admin:list，**不新增权限字符** ——
--       37 号 §3.1「管理端 sys 侧费用页走 AdminKbFaqController 类级鉴权先例；
--       不新增 @SaCheckPermission 权限字符」。与 V2.2.15 的
--       「运营概览/全部账号/全部家庭/全部宝宝/记录明细」五页共用同一 list 字符同款：
--       菜单 perms 只做显隐登记，接口侧靠类级 @SaCheckLogin(sys) 兜底，
--       零方法级注解，故不会产生「没有菜单行对应的孤儿权限字符」。
--       代价是权限粒度较粗（授权费用页 = 授权整组运营只读页），如实登记为遗留。
--
-- component 必须逐字 babylog/expense/index，否则 permission.ts 的 glob
--       装配退化 404（V2.2.15 / V2.2.25 先例）；ui 侧页由 K16 后续批次落地。
-- visible = '1'（隐藏）：ui views/babylog/expense/index.vue 尚未落地，
--       现在置 '0' 会在管理端导航点出 404 组件（V2.2.9 注释同款）。
--       ui 页面就绪时翻回 '0'（一条 UPDATE），留痕给该批次。
-- 只读边界：只挂 list 字符，不提供任何新增/编辑/删除/导出按钮（V2.2.15）。
-- super_admin 走通配权限，无需 sys_role_menu 授权数据。
-- 边界：只 INSERT sys_menu；不碰 19 张 SyncTable、不新增应用版本号、
--       不动 bl_expenses 数据、不改任何既有迁移（checksum 锁死）。
-- =============================================================

INSERT IGNORE INTO sys_menu (id, parent_id, menu_name, menu_type, path, component, perms, icon, sort, visible, status, create_by, create_time, deleted) VALUES
    (5080, 5000, '费用记录', 'C', 'expense',      'babylog/expense/index', 'babylog:admin:list', 'list', 12, 1, 0, 1, NOW(), 0),
    (5081, 5080, '费用查询', 'F', '',            '',                      'babylog:admin:list', '',      1, 0, 0, 1, NOW(), 0);
