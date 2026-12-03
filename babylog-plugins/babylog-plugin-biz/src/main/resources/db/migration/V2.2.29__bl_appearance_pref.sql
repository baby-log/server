-- =====================================================================
-- 链 C 首节点 · 外观偏好全端化 + 按账号同步
-- 契约：独立产品规划/40-外观偏好全端化与按账号同步统一契约-2026-12-03.md §四
--       输入终裁 39 号 §11.1 ①（甲：服务端专用表 + Flyway V2.2.29）
-- =====================================================================
-- 专用表契约头（照抄 V2.2.24 / V2.2.21 / V2.2.20 / V2.2.19 / V2.2.18 先例）：
--   * bl_appearance_pref 是**服务端专用表（第 7 个）**：不进 SyncTable 枚举、
--     不参与 /sync/changes、不参与 /sync/push、不进 outbox、不发 bl_notice。
--     ⇒ 19 张 SyncTable 契约锁（SyncTable / SyncViewRegistry / SyncCategory 及
--       6 个测试的 19 断言、iOS/TV 清单锁 15）全部零改动。
--   * user_id BIGINT NOT NULL：服务端按 app-user 裸 token 盖章，客户端绝不传
--     （V2.2.18:9-10 教训：漏写落 DEFAULT 0 拉不到）。
--   * **与 E2 先例的唯一实质差异（40 号 §3.3）**：读侧只按当前 user_id
--     **单账号**（不走 user_id IN visibleUserIds 家庭可见），一个账号至多一行
--     ⇒ UNIQUE KEY (user_id)、PUT = 幂等 upsert、仅 GET + PUT 两方法。
--   * 只留审计四列 + deleted 软删；**无 version / server_updated_at 同步四件套**。
--   * 默认值：skin DEFAULT 'A'（④ 三皮肤 A/B/C 全端可用、默认 A）；
--     appearance_mode DEFAULT 'SYSTEM'（⑤ 四档 SYSTEM/LIGHT/DARK/NIGHT、
--     默认跟随系统）。两列均为封闭枚举，应用层白名单校验，非法值 1001。
--   * 两字段均 VARCHAR 字符串、NOT NULL、有 DEFAULT；无 Long / 无布尔 / 无 DECIMAL
--     ⇒ 40 号 §5.4「全项目最窄 REST 契约面」，天然规避 Long 全字符串、
--     TINYINT 1/0、null 键缺省三坑。
--   * 无任何跨库 JOIN，SQL 只用 bl_ 单表 DDL；MySQL DDL 隐式提交，不进事务。
-- =====================================================================

CREATE TABLE `bl_appearance_pref` (
    `id`                    BIGINT       NOT NULL                COMMENT '主键（雪花 ID，禁自增；本端点不下发）',
    `user_id`               BIGINT       NOT NULL                COMMENT '归属用户 id（服务端按 app-user 裸 token 盖章，客户端绝不传；读侧只按当前 user_id 单账号）',
    `skin`                  VARCHAR(8)   NOT NULL DEFAULT 'A'    COMMENT '皮肤枚举 A/B/C（应用层白名单校验）；默认 A；JSON 键 skin，字符串',
    `appearance_mode`       VARCHAR(12)  NOT NULL DEFAULT 'SYSTEM' COMMENT '明暗枚举 SYSTEM/LIGHT/DARK/NIGHT（应用层白名单校验）；默认 SYSTEM 跟随系统；JSON 键 appearanceMode，字符串',
    `deleted`               TINYINT(1)   NOT NULL DEFAULT 0      COMMENT '软删标记：0 正常 1 删除（本节点无 DELETE 端点；PUT upsert 命中软删行复位为 0；读侧恒过滤，不下发该列）',
    `create_by`             BIGINT       DEFAULT NULL            COMMENT '创建人（审计）',
    `create_time`           DATETIME     DEFAULT NULL            COMMENT '创建时间（审计）',
    `update_by`             BIGINT       DEFAULT NULL            COMMENT '更新人（审计）',
    `update_time`           DATETIME     DEFAULT NULL            COMMENT '更新时间（审计，仅审计不参与冲突判定，40 号 §6.2）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_appearance_user` (`user_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = '外观偏好（服务端专用表 · 按账号单账号读 · 不进 SyncTable · 不参与 /sync/changes）';
