-- =====================================================================
-- K15 / M83 · R4 费用记录（E2 期一 REST 记账本）
-- 契约：独立产品规划/37-R4费用记录统一契约-2026-11-30.md §六（模型定稿）
--       独立产品规划/35-... §八 步骤 3 / 独立产品规划/36-... §4.2
-- =====================================================================
-- E2 契约头（照抄 V2.2.21 / V2.2.20 / V2.2.19 / V2.2.18 四个专用表先例）：
--   * bl_expenses 是**服务端专用表**：不进 SyncTable 枚举、不参与 /sync/changes、
--     不参与 /sync/push、不进 outbox、不占 /sync/ 开头的同步端点、不发 bl_notice。
--     ⇒ 19 张 SyncTable 契约锁（SyncTable / SyncViewRegistry / SyncCategory 及
--       6 个测试的 19 断言、iOS/TV 清单锁）全部零改动。
--   * user_id BIGINT NOT NULL：服务端按 app-user 裸 token 盖章，客户端绝不传
--     （V2.2.18:9-10 教训：漏写落 DEFAULT 0 拉不到）；读侧 user_id IN visibleUserIds
--     过滤，不存在/无权不区分，避免枚举探测。
--   * 只留审计四列 + deleted 软删；**无 version / server_updated_at 同步四件套**
--     （E1 才需要，Q7 终裁 E2 分两期，期一不做任何「兼容 E1」预置）。
--   * amount / quantity / unit_price 用 DECIMAL(10,2)：全业务表首次定点小数，
--     绝不照抄 VISIT.cost 的 DOUBLE/Double；JSON 里三个金额一律字符串（Q9）。
--   * 首版不落 receipt_attachment（Q8-3）、不落 size_snapshot（34 §10.2 不加第四快照列）。
--   * 无任何跨库 JOIN，SQL 只用 bl_ 单表 DDL。MySQL DDL 隐式提交，不进事务。
-- =====================================================================

CREATE TABLE `bl_expenses` (
    `id`                    BIGINT       NOT NULL                COMMENT '主键（雪花 ID，禁自增；JSON 下发为字符串）',
    `user_id`               BIGINT       NOT NULL                COMMENT '归属用户 id（服务端按 app-user 裸 token 盖章，客户端绝不传；读侧 user_id IN visibleUserIds）',
    `child_id`              BIGINT       DEFAULT NULL            COMMENT '所属宝宝 id（NULL = 全家/共用，Q8-2）',
    `category`              VARCHAR(32)  NOT NULL                COMMENT '费用品类（12 值枚举，应用层校验）：FORMULA/SUPPLEMENT/MEDICINE/DIAPER/FOOD/CARE/CLOTHING/TOY/GEAR/MEDICAL_SERVICE/SERVICE/OTHER；与 products.category 同名但语义不同（费用分类 vs 产品分类）',
    `product_id`            BIGINT       DEFAULT NULL            COMMENT '关联产品档案 id（可选；JSON 键 productId，序列化照抄 feedings.productId 既有写法，Long 字符串）',
    `product_name_snapshot` VARCHAR(100) DEFAULT NULL            COMMENT '商品名快照（01A 快照冗余：档案改名/删除不污染历史）',
    `brand_snapshot`        VARCHAR(100) DEFAULT NULL            COMMENT '品牌快照',
    `spec_snapshot`         VARCHAR(100) DEFAULT NULL            COMMENT '规格快照（可含 R3 的 model/size 文本）',
    `amount`                DECIMAL(10,2) NOT NULL               COMMENT '金额（元）；DECIMAL 定点小数，服务端 ROUND_HALF_UP 到 2 位；JSON 字符串',
    `quantity`              DECIMAL(10,2) DEFAULT NULL           COMMENT '数量（可选）；JSON 字符串',
    `unit_price`            DECIMAL(10,2) DEFAULT NULL           COMMENT '单价（可选）；JSON 键 unitPrice、JSON 字符串',
    `purchased_at`          BIGINT       NOT NULL                COMMENT '购买日期（epoch millis）；JSON 键 purchasedAt 为 Long 字符串（detectedAt/startedAt 同口径无例外）',
    `channel`               VARCHAR(32)  DEFAULT NULL            COMMENT '渠道（电商/商超/母婴店/医院等自由文本）',
    `merchant`              VARCHAR(100) DEFAULT NULL            COMMENT '商家',
    `note`                  VARCHAR(500) DEFAULT NULL            COMMENT '备注',
    `deleted`               TINYINT(1)   NOT NULL DEFAULT 0      COMMENT '软删标记：0 正常 1 删除（REST DELETE = 逻辑删；读侧恒过滤，不下发该列）',
    `create_by`             BIGINT       DEFAULT NULL            COMMENT '创建人（审计）',
    `create_time`           DATETIME     DEFAULT NULL            COMMENT '创建时间（审计）',
    `update_by`             BIGINT       DEFAULT NULL            COMMENT '更新人（审计）',
    `update_time`           DATETIME     DEFAULT NULL            COMMENT '更新时间（审计）',
    PRIMARY KEY (`id`),
    KEY `idx_user_deleted_purchased` (`user_id`, `deleted`, `purchased_at`),
    KEY `idx_user_category` (`user_id`, `category`),
    KEY `idx_child` (`child_id`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci
  COMMENT = 'R4 费用/购买记录（服务端专用表，E2 期一；不进 SyncTable、不参与 /sync/changes）';
