# server · PROGRESS

> 本仓此前无 `PROGRESS.md`（批次流水散见 `CHANGELOG.md` 与工作区日志）。按 `独立产品规划/23` §五 K0 要求，自本节点起建立进度台账，首条即基线锚点。

## K0 · 基线锚点（2026-11-23 · 节点制起点）

- 本地基线 tag `babylog-v2.4.1` → `f229ab8`（当前 HEAD / `develop`）；六仓同名、仅本地、未 push、不占 M 批次；上游 `v2.5~v3.2` 框架历史 tag 未动。本行属 K0 授权文档改动，未 commit。

## M69 · 媒体存储底座 · 服务端（K2，2026-11-23~24）

- **节点**：K2「② V3 前地基」，只改 server 仓；基线 HEAD `f229ab8` / `develop`；M 号 **M69**（写前 grep 六仓 PROGRESS 占用 0）。
- **契约**：消费 `24` 号 ② 媒体表 / ③ 存储适配器 / ④ 淘汰契约；红线以 `22` §七为准（**V3 前零画面数据**）。`24` 号原文未改一字。
- **落库**：Flyway `V2.2.18__bl_media.sql` → `bl_media_file` / `bl_media_quota`，**服务端专用表，不进 `SyncTable` 枚举 / 不参与 `/sync/changes`**（不新增第 20 张同步表）；`user_id` 必填语义列、`used_bytes` 由文件行聚合不落冗余列。
- **适配器**：`local` / `cos` / `oss` 三后端统一接口；S3 侧复用 file 插件同款 AWS SDK v2 2.49.3 与 `babylog.file.*` COS 配置键（零 yml 改动），因 ArchUnit C1 禁跨插件依赖而在 biz 内自建 media 垂直域。每行固化 `storage_backend` + `object_key` **按行路由** ⇒ 配置变更只对新写入生效，存量走 `POST /babylog/media/migrate` 手动工具。
- **端点**：App `/app/babylog/media`（上传 / 查 / 列 / 下载 / 删除 / 确认 / 配额读 7 个）+ 管理端 `/babylog/media`（配额调整 / 淘汰诊断 / 迁移 / 后端诊断 4 个）；签名、全局契约坑、错误码 8420~8427、xxl-job 配置清单见 `babylog-plugin-biz/docs/media-endpoints-M69.md`。
- **淘汰**：`MediaRetentionService` 三类（已确认 2h / 未确认 3 天 / 容量满删最早）+ 保护（已关联记录 / 定稿帧）+ **先物理删再逻辑删**两步（④-3 授权 K2 自定顺序，失败保留 DB 行可重试）；`MediaRetentionJob` 只出 `@XxlJob` 代码与配置清单，**AI 不启 xxl-job**。
- **验证**：biz 单测 **281/281**、ArchUnit `P0ArchitectureTest` **24/24**、`clean package` fat jar 内嵌常量池核验通过（26 media 类 / V2.2.18 SQL / 3 端点 job 类 / 8 个 MEDIA_ 错误码 / mtime=当刻）；本地后端 5 例真实文件系统实测。
- **未过 / 移交**：dev 18080 冒烟**未跑**（本机无 MySQL / 3306 无监听 / 无 mysql 客户端 / 服务未起；脚本 `/tmp/k2_media_smoke.sh` 已备）；COS 后端**未实测**（dev 未注入凭据）；xxl-job 任务创建交龙哥。
- **状态**：待龙哥综合验收；**未 commit / 未 push**（`PROGRESS.md` 为 `??` 未跟踪，按 23 §2.2-3 追加即可，勿擅自 git add）。

## M71 · 站内通知 + 单人确认 + 时间口径 + 无头异常 · 服务端（K4，2026-11-24）

- **节点 / 范围**：K4「② 接收侧闭环」，M 号 **M71**（写前 grep 六仓 PROGRESS 占用 0）。改 server + Mini 两仓为主，四端（Android/iOS/TV）读侧评估为**零改动**。基线 HEAD `43a35e4`/`develop`（K2 只 commit 未 push）；消费 `24` 号 ⑤ 站内通知 / ⑥ 单人确认 / ⑦ 无头异常，原文未改一字。
- **落库**：Flyway `V2.2.19__bl_notice.sql` → `bl_notice`，**服务端专用表，不进 `SyncTable` 枚举 / 不参与 `/sync/changes` / 端点不占 `/sync/*`**（不新增第 20 张同步表）；含 4 个审计列 `create_by`/`create_time`/`update_by`/`update_time`（继承 `BaseDO` 自动填充，K2 媒体表同款）。`user_id` 必填语义列按 token 盖章、`server_updated_at ON UPDATE` 自动维护双段游标。
- **端点**（`BabyLogNoticeController`，类级 `@SaCheckLogin(app-user)`、裸 token）：`POST /app/babylog/notice/events`（构造事件·K4 接收侧验证入口，零画面）/ `GET /changes`（按 `visibleUserIds` 家庭读侧拉取式、双段游标 `since+sinceId`，`nextSince` 原样回传）/ `POST /{id}/confirm`（version 乐观锁 CAS，先到者赢、后到者出 `conflicts` 拉取）。错误码 8440~8443（8440+ 全仓 0 命中所选新段）。
- **单人确认 + 时间口径**：`version` 是 CAS 的 WHERE 条件（非同步游标），`server_updated_at` 才是增量拉游标，两套绝不混用；先到者 `confirmed=1` + `businessTime=detectedAt`（13:30 识别 / 13:50 确认 ⇒ 正式记录业务时间=13:30，`confirmedAt` 只作审计），后到者 `confirmed=0` + `conflicts`（结构对齐 M53 `SyncConflictVO`）出队拉取。**服务端不代写正式记录**：客户端拿 `businessTime` 走既有 `/sync/push` 到 19 张同步表，自动检测永不自动落库保持。
- **无头异常**：纯函数规则引擎 `HeadlessAnomalyRule.detect(...)` 两条（醒来无入睡 `WAKE_WITHOUT_SLEEP` / 结束无开始 `END_WITHOUT_START`）；命中逐条合成**单点行**（只有 `eventAt` 一个时间点 + `isHeadless`/`isAbnormal`=1）+ 异常站内消息，全体成员可见；不伪造配对、不假装完整会话、不复用同 ID 收尾、不造第二条结束行（对 `15` §二 的契约扩展而非改写）。配对齐全则返回空列表、不造假异常。
- **V3 前零画面**：`events` 只接结构化事件点（type + at，零字节），不接摄像头/麦克风、不定义 `bl_alert_rule` 阈值外的东西、不实现 K9 采集。
- **验证**：`mvn -pl babylog-plugins/babylog-plugin-biz test` **307/307**（原 281 + 新增 26：`HeadlessAnomalyRuleTest` 9 / `NoticeServiceTest` 17）、ArchUnit `P0ArchitectureTest` **24/24**（biz jar 内 20 个 notice 类全在扫描路径，A8 表前缀 `bl_` / A11 类级鉴权 / C1-C2 跨插件 / A10 无 `last()` / A12 无 `${}` 全绿）、`test-compile` 全绿。单测层覆盖 13:30/13:50 时间口径、两人确认仅一人成功 + conflicts、单点行如实落库 + 异常标记、`visibleUserIds` 隔离（非家庭成员 8440 / 单用户 scope 排除他人行）、「记游标 → 增量拉」、刚落库 `serverUpdatedAt` 未回填时键缺省不输出 `"0"`。
- **未过 / 移交（如实登记）**：`23` §五 K4 五项构造事件冒烟**全部未跑**——本机 dev 18080/3306 无监听、无 dev jar、无 mysql 客户端、无登录态，无法注册/登录换 app-user token；补跑条件：龙哥在有库环境起 dev 服（Flyway V2.2.19 已建表）+ 三个 token（同家庭两成员 + 非成员）+ `bash /tmp/k4_notice_smoke.sh`（脚本 `bash -n` 通过、缺凭据时 SKIP 不伪造结果）。K0 四项 / K2 三项 / K3 三项遗留不随本节点关闭；K4 新登记：通知端点未纳入 `AdminControllerPermissionContractTest`（本节点不涉管理端）、`POST /events` 为接收侧验证入口（K9 采集侧接真实事件点时须复用规则引擎语义并复核鉴权/限流）。
- **状态**：待龙哥综合验收；**未 commit / 未 push**（惯例 A）。四端读侧零改动（通知是小程序内轻量站内消息、按家庭读侧拉取；Android 隐私政策已明写「不接推送 SDK」，不引 SDK / 不改权限 / 不动签名 / 不建本地通知表，不为凑四端硬改）。

## M73 · V3.0 AI 第一批 · 服务端（K5，2026-11-24）

- **节点 / 范围**：K5「③ V3.0」，M 号 **M73**（写前 grep 六仓 PROGRESS `M73` 占用 0）。只改 server 仓；基线 HEAD `43a35e4`/`develop`（K4 M71 仍在工作区未提交）。消费 `09` 会话 R + `10` §十 + `24`，红线以 `22` §七为准。
- **拍板（龙哥 2026-11-24，四问一次定）**：① 额度 = **设额度 + 超限拒绝**（`PARSE_RECORD` 20 次/天、`WEEKLY_REPORT` 2 次/周，数值只落 yml）；② 周报 = **仅按需生成**（不引 xxl-job）；③ 计次 = **家庭 × 功能**；④ **不做付费入口**（V3.0 无支付通道、小程序禁支付引导）。
- **落库**：Flyway `V2.2.20__bl_ai_quota_scope.sql` —— `bl_ai_quota` 加 `scope_key`（`F:<family_id>` 家庭共享 / `U:<user_id>` 无家庭），唯一键 `uk_user_feature` → `uk_scope_feature`，`user_id` 退为「最后操作人 + 审计」。**为什么不直接加 family_id**：无家庭时 `family_id=0` 会让所有单用户撞同一行互相吃额度，且唯一索引对 NULL 各自独立、拦不住并发首建。表仍是服务端运营表：**不进 `SyncTable` 枚举 / 不参与 `/sync/changes`**（不新增第 20 张同步表）。
- **AI 接线（不新造）**：只走 `plugin-ai` 的 `IAiFacade` 契约（biz pom 新增 `babylog-plugin-ai-api`，ArchUnit A1/A2 放行 `com.babylog.ai.api..`），**零新 SDK、零 ChatClient 自装配**；选 `dynamicChat`（无静态兜底）——补录/周报拿不到模型就该明说拿不到，不能用兜底文案冒充 AI。
- **端点**（`BabyLogAiController`，类级 `@SaCheckLogin(app-user)`、裸 token、路径不占 `/sync/*`）：`POST /app/babylog/ai/parse-record`（自然语言 → 草稿，`needConfirm` 恒 true）/ `POST /app/babylog/ai/weekly-report`（按需生成）。**两个都只产草稿、不落库**：19 张同步表一行不写、不进 outbox，正式记录仍由客户端确认后走既有 `/sync/push`（沿用 K4「自动检测永不自动落库」）。
- **计次（范围 A）**：预占 → 失败回滚。占位是**单条条件更新** `SET quota_used = quota_used + 1 WHERE scope_key=? AND feature=? AND quota_used < quota_limit`，影响行数 0 即 `8460`；没有「先 select 再 +1」的裸读改写。窗口 `reset_at` 到期条件归零（幂等），DAILY=次日 00:00 / WEEKLY=下周一 00:00；首建并发由 `(scope_key, feature)` 唯一键兜底（落败方吞 `DuplicateKeyException` 不重试）。未配置的功能 = 不限次只计次（`HANDWRITING_IMPORT` 只留枚举位，V3.1 再做）。
- **降级（范围 C，复用既有码）**：无 provider / 无可用 Key → **`5020`**（AI 模型未配置，不新造码、不改 5020 语义）；配了但调用不通（Key 失效 / 余额 / 限流 / base-url 不可达）→ **`5022`**；模型输出不合 JSON 约束 → `8461`；全部**不抛 5xx、不返空草稿、不输出伪造内容**，且 AI 失败一律回滚额度。
- **周报（范围 D）**：5 张同步表只读聚合（feedings / diapers / sleeps / pump_sessions / measurements，`user_id IN visibleUserIds`），**数字由服务端算、模型只写 3~5 句解读**（模型没有编数据的入口）；睡眠按与窗口重叠分钟计；周报不落库、不发通知。
- **错误码**：新增 `8460 AI_QUOTA_EXCEEDED` / `8461 AI_DRAFT_UNPARSEABLE` / `8462 AI_CHILD_NOT_VISIBLE` / `8463 AI_REPORT_WINDOW_INVALID`（写前复核 8440~8443 K4 已占、8444+ 空闲）。
- **验证**：`mvn -pl babylog-plugins/babylog-plugin-biz test` **335/335**（原 307 + 新增 28：`AiQuotaServiceTest` 12 / `BabyLogAiServiceTest` 10 / `RecordDraftParserTest` 6）；ArchUnit `P0ArchitectureTest` **24/24**；`clean package` fat jar 三件套核过（退出码 0 / mtime 10:35 / 内嵌 biz jar 8 个 `ai` 包 · `V2.2.20` SQL · yml `PARSE_RECORD` · biz-api 常量池含 `AI_QUOTA_EXCEEDED`）。
- **未过 / 移交（如实登记）**：dev 18080 冒烟**未跑**——本机 18080/3306 无监听、无 java 进程、无 mysql 客户端、无登录态；脚本 `/tmp/k5_ai_smoke.sh` 已备（`bash -n` 通过，缺凭据打印 SKIP 且退出码 2，不伪造结果）。补跑条件见 `docs/ai-endpoints-M73.md` §七。K0 四项 / K2 三项 / K3 三项 / K4 三项遗留不随本节点关闭。
- **新登记移交**：①「base-url 不可达」按「配了但打不通」归 `5022`（`09` R 字面写 5020；如要合并改 `AiErrorMapper` 一行）② `weeklyReport` 的 `stats` 目前不含医疗类（用药/疫苗/就医），K6 若要在周报里展示再扩 ③ 额度按家庭计次 ⇒ 家庭新成员加入后与既有个人额度行的合并逻辑已在迁移里处理，但「成员退出家庭」不会把额度拆分回去（只登记）。
- **状态**：待龙哥综合验收；**未 commit / 未 push**（惯例 A）。

## M76 · 育儿知识库 · 服务端 KB/RAG 底座（K6-S，2026-11-25，工作区未提交）

- **节点 / 范围**：K6-S「③ V3.0」（S=Server，与 K6-A/B/C 客户端并列、**不占 `23` §四 K0~K12 总表编号**、与 `09` 号 S1~S4 无关），M 号 **M76**（写前 grep 六仓 PROGRESS `M76` 占用 0、全局上限 M75）。只改 server + ui 两仓；基线 HEAD server `06c3cbc` / ui `7fb174e`（本会话实测），其余四仓零改动。
- **第一道门禁（`09` R）**：龙哥 2026-11-25 拍板 `KB_QA = 10 次/天 DAILY`；随后选 **「C 授权落点微调」** —— 本节点把 KB_QA 额度改为参数中心 `sys_config` 可配（回落 yml），V3 购买引导 / 虚拟支付 / 线下购买 / 个人主体支付能力**移交主会话**，节点不改归档事实、不做付费入口。
- **上游复用（不重造 RAG）**：`babylog-plugin-ai-kb` / `ai-kb-api` 已有完整 simple / BM25 / HybridFusion / RRF / rerank / 溯源骨架，`07` 号拍板不部署 Milvus ⇒ 本节点**只走 `IKnowledgeBaseFacade` 契约 + `IAiFacade.dynamicChat`**，不重造解析 / 分块 / 检索 / 重排；biz 新增依赖仅 `babylog-plugin-ai-kb-api`（契约 jar，dependencyManagement 已仲裁），零新 SDK / 零新中间件 / 不启 `plugin-message`。
- **落库**：Flyway `V2.2.21__bl_kb_faq.sql` 建 `bl_kb_faq`（条目化 FAQ，`source` 必填、正文应用层限 2000 字）与 `bl_kb_favorite`（纯关联表、不带 `deleted`、取消收藏物理删、`uk_user_faq` 兜底并发），并预置 `sys_config` 的 `babylog.ai.quota.kb_qa.limit = 10`（`id=5`、`INSERT IGNORE`、`config_type=N`）。两表**服务端专用**：不进 `SyncTable`、不参与 `/sync/changes`、不进 outbox、端点不占 /sync/ 开头的同步端点、不发 `bl_notice`；19 张同步表零改动。
- **端点**：App `/app/babylog/kb`（类级 `@SaCheckLogin(app-user)`、裸 token）7 个——`GET /categories`、`GET /faqs`、`GET /faqs/{faqId}`、`GET /favorites`、`POST /favorites`、`DELETE /favorites/{faqId}`（全免费）+ `POST /ask`（计 `KB_QA`）；管理端 `/babylog/kb/faq`（类级 `@SaCheckLogin(sys)`）3 个——`GET /list`、`POST /save`、`DELETE /{id}`。字段、全局契约（Long 字符串 / 整数 1/0 / null 键缺省）、降级表见 `babylog-plugin-biz/docs/kb-endpoints-M76.md`。
- **三条红线（`10` §4.1）**：① `source` 必填（`8465`）+ RAG 引用透传 `fileName/docId/chunkId`；② `KbDisclaimer.TEXT` 固定免责「仅供参考，不构成医疗建议，异常请及时就医」在每个问答响应（含降级）恒下发；③ 检索为空 / 模型返回空 ⇒ **一次模型都不调**、不占额度、返回空答案 + 空引用 + `degraded=1`，正常路径 `citations` 恒非空。禁用词清单只写进代码注释，0 处用于 UI / 接口 / prompt 文案。
- **额度（门禁 C）**：`AiFeature.KB_QA` 三处逐字一致（枚举 / yml / 落库）；`AiQuotaService` 新增**三参** `reserve(..., limitOverride)`，两参重载恒传 `null` ⇒ K5 行为与既有单测零变更；覆盖时同步已存在行的 `quota_limit`（后台改额度对存量用户即时生效），首建行也写覆盖值。`AiQuotaConfigReader` 用 `JdbcTemplate` 单表只读 `sys_config`（`deleted = 0`），实时查库无缓存，避免跨插件 import system 实现层踩 ArchUnit C1；缺失 / 非数字 / 负数回落 yml，`0` = 不限次。
- **FAQ 与 RAG 的关系（最易误读）**：FAQ 表负责浏览 / 分类 / 关键词搜索 / 收藏（列表过滤，**不是向量检索**）；RAG 问答引用来自**上游 ai-kb 知识库分块**，上游文档灌入走既有 `/ai/kb/doc`。当前 `kb-store.json` 为空 ⇒ 问答在灌入前返回「无可引用资料」降级响应，这是红线三的正确行为、不是缺陷；灌入属环境依赖，登记遗留。
- **验证**：biz 单测、ArchUnit `P0ArchitectureTest`、`clean package` fat jar 内嵌三件套、ui `pnpm typecheck` + `pnpm build` 的实测数字见本节点四问报告；dev 18080 冒烟**未跑**（本机 18080/3306 无 LISTEN、无 dev java / mysqld、无登录态、Flyway 未到 V2.2.21、向量库为空、AI Key 未配），补跑用例见 `docs/kb-endpoints-M76.md` §九，如实登记、不伪造、不阻塞。
- **新登记移交**：① 上游知识库文档灌入（走 `/ai/kb/doc`，本节点不改上游）② 管理端菜单行 / 方法级 `@SaCheckPermission` / `AdminControllerPermissionContractTest` 三处配套（K3 先例；本节点不新增权限字符）③ `sys_config` 直查在微服务拆库后须补 `IConfigFacade` 契约（架构欠账）④ 个人主体支付能力 / V3 购买引导 / 虚拟支付 / 线下购买**移交主会话**，含「个人主体不能支付」过时事实的订正建议 ⑤ K5「数值只落 yml」口径按本段文末追加登记（KB_QA 例外：参数中心可配），旧语义与行为不改 ⑥ K0/K2/K3/K4/K5/K6-A/K6-B 既有遗留不随本节点关闭。
- **状态**：待龙哥综合验收；**未 commit / 未 push**（惯例 A）；不填 `23A` 验收结论列、不自行判定验收、不生成 K6-C / K7 提示词。


### K7 / M78 · 隐私政策改版（server 零改动 · 2026-11-25）

- 本节点未改 server 任何文件：隐私政策单一源与生成链在 `BabyLog-Android/docs/privacy/`，服务端不含政策文案载体。
- 本批 fat jar **不参与出包**（无政策载体；且 fat jar 内嵌 prod yml，禁传公开 Release）。
- 六端产物与出包留痕见 `发布包/K7-M78-隐私政策改版/`（`BUILD-LOG.md` 含逐端退出码 / 时间戳 / SHA-256）。
- 未跑：dev 18080 冒烟（18080 / 3306 `nc` CLOSED、无 dev 服、无登录态），按 K2~K6 先例如实登记、不阻塞验收。
- **未 commit / 未 push**；不自行验收、不生成 K8 提示词。

### K8 / M79 · 画面云同步开关解锁（server 门禁对齐 · 2026-11-25）

- **结论**：K8 服务端**零业务端点改动**。「已开云同步」唯一等价判据 = 有效 app-user token（`BabyLogMediaController` 类级 `@SaCheckLogin(type = StpAppUtil.TYPE)`、`currentUserId()` 从 `LoginContext.getUserId()` 取），不新增第二套状态、不改 19 张同步表语义、不碰 `/sync/` 同步端点。
- **交付**：新增 `MediaCloudSyncGateTest.java`（4 例：类级 app-user 登录注解 / `MediaUploadCmd` 无 `userId` 字段 / `bl_media_file`·`bl_media_quota` 不在 `SyncTable.values()`（仍 19 项）/ 7 个端点路径逐字对齐 M69）与 `docs/media-cloud-sync-gate-K8-M79.md`；`BabyLogMediaController` `@Operation` summary、`MediaFileService` / `MediaUploadCmd` 类注释从「V3 前零画面数据」订正为 K8 解锁后静态画面语义，业务逻辑与签名零改动。
- **沿用 K2**：端点、错误码 8420~8427、video 类 8423 拒收、两步删、保留/淘汰策略（`24` ③/④）全部不改；两张媒体表仍是服务端专用表、不参与同步通道。
- **验证**：Task #2 留痕 biz 全量 **355/355**、ArchUnit **24/24** BUILD SUCCESS；dev 18080 / 3306 未起，冒烟未跑（按 K2~K7 先例如实登记、不阻塞验收）。
- **边界**：fat jar 不参与出包（内嵌 prod yml 禁传公开 Release）；不做付费入口、不读/不改 `sys_config`、不生成 K9。
- **状态**：待龙哥综合验收；**未 commit / 未 push**；零对外动作（1Panel 上传 / 4G 自测 / 商店三处字段 / 真机安装 / push 全归龙哥）；不填 `23A` 验收结论列、不自行判定验收。

### K10 / M81 · 设备绑定 + 按钮进行中行闭环（server 契约锁 · 2026-11-26）

- **开工门禁拍板（龙哥 2026-11-26）**：① 端别范围 = **零业务代码·全端对齐**（server 零业务改动，仅契约对齐测试 + 文档；四端各补单测锁）② 验证形态 = **仅契约 + 单测锁**，不做 UI 载体 ③ M 号申报 **M81**（写前六仓 `PROGRESS.md` grep `M81` 复核 0 命中）④ `26` #4 新规确认（验收通过后 commit+push）⑤ 放行总纲「**全部确认·按推荐开工**」（边界 A / 26 六条 / 27 四条 / 门禁甲 / 两处口径差按最新拍板）。
- **关键发现（本节点定位依据）**：`24` §八 的设备绑定 + 按钮进行中行闭环能力**几乎全部已存在于 V2 既有代码且已验收**——`BabyLogDeviceBindController` 四端点 / `bl_device` / 8400~8403（M45）、`SyncTable` 19 项含 `FEEDINGS`、M53 的 `in_progress=1` 下发 + 同 ID 收尾软删、计时五列齐备。⇒ 按「零新增端点/表/码/通道、不碰 19 张同步表语义」红线，K10 实质是「闭环验证 + 契约锁死」节点，不写新功能。
- **交付（本仓业务源码零改动）**：新增 `babylog-plugin-biz/src/test/java/com/babylog/biz/contract/K10ContractLockTest.java`（6 例，纯反射 / 查表、不启 Spring 上下文）锁：device-bind 四端点路径与 apply/poll 匿名·confirm/deny app-user 登录策略、8400~8403 恰四码且无 8404+、`SyncTable.values()` 恰 19 项且不含 device/event/button 表、`syncSpecs()`=19 / `baseSpecs()`=4 / `BaseDataTable.values()`=4、FEEDINGS 无 `in_progress=0` 拉取谓词（M53）且 `rejectNullProperties` 恰 `inProgress`、计时五列类型 Integer/String/Long/Integer/Integer。
- **验证（真跑）**：`-pl :babylog-plugin-biz test` **361/361**（基线 355 + 新增 6）、0 failures / 0 errors / 0 skipped、BUILD SUCCESS；`-pl :babylog-admin-server -am -Dtest=P0ArchitectureTest -Dsurefire.failIfNoSpecifiedTests=false test` **24/24** BUILD SUCCESS。dev 18080 全链跨端冒烟未跑（环境依赖，统一移到 V3 发布收口补跑，按 K2~K9 先例如实登记、不阻塞验收）。实跑 Java 25（语法均 17 兼容，未受影响）。
- **边界**：零业务端点改动、零新增端点 / 表 / 错误码 / 设备事件流通道、不改 19 张同步表语义、不做固件（K11）、不改 `23` 号正文及其它归档原文；fat jar 不参与出包。
- **状态**：待龙哥综合验收；**未 commit / 未 push**（按 `26` #4 须龙哥明确「综合验收通过」后才执行）；不填 `23A` 验收两列、不自行判定验收、不生成 K11 及以后任何节点提示词；`28` §九 九项遗留照单携带、不随本节点关闭。

### K13 · V3 全量补齐统一契约 + 第七仓基线（server 基线留痕 · 2026-11-28）

- **本仓零改动**：K13 为框架级零业务代码节点（同 K12 先例、**不写 M 号**，`33` §四），本仓源码 / 配置 / 版本字段 / 权限清单 / 隐私物料**零改动**，仅按 `23` §三 追加本段基线留痕。
- **基线实读（开工 + 收尾）**：`server` 分支 `develop`、HEAD `1f546eb`，与 `33` §九基线逐字一致；staged 全 0、dirty 0、无 `babylog-v3*` tag；12/12 远端 develop == 本地 HEAD、12/12 master 未动（第七仓另论：本地 `git init -b master`、0 commit、remote 空）。
- **门禁 (b) 两处 test 临时改动**：不涉及本仓（在 iOS `BabyLog/Network/HTTPClient.swift` + Mini `utils/config.js`），已按门禁 b=甲 精确改回、两仓各 0 dirty；本仓零残留。后续任何 V3 commit 仍须先排除或改回、绝不 `git add -A`、禁止把 test 域名提交进 develop / master（`32` §三.2）。
- **节点交付（仓外）**：`独立产品规划/32-V3全功能统一契约.md`（14 节，含 `33` §4.3 22 行「A5 起未做功能→节点」映射表 + §3.1 六类「保留、依据」）；第七仓 `BabyLog-Sentinel/` 本地骨架 9 文件（`git init` + README/PROGRESS/CHANGELOG/.gitignore + 最小 Android 占位工程；零业务代码 / 零 SDK / 零摄像头·麦克风权限 / 零模型权重 / 零 commit·push）；gitee + GitHub 双远端空仓未建好 → 登记「远端待关联」，AI 不代建、不 push。
- **边界 / 红线**：不改六仓源码内容、不接摄像头·麦克风、不引第三方 SDK、不自训模型、不预先定硬件 BOM、不 commit / 不 push / 不 merge / 不打 tag / 不出包·部署 / 不碰正服·测试环境·数据库 / 不起 18080 / 不跑冒烟 / 不改版本字段 / 不改隐私政策单一源；不填 `23A`「已验收 / 验收结论」两列、不自行判定验收、不生成 K14 及任何后续提示词；不编辑 `22`~`31`/`33`/`23` 正文/`24` 归档原文。
- **状态**：待龙哥综合验收；`28` §九 九项 + K0~K12 累积遗留 + 环境依赖冒烟照单携带、不随本节点关闭（按 `33` §4.3 分别落 K21 / K23 发布收口 / 龙哥）。报告后即停；通过后主会话才按 `23` §2.5 生成 K14 提示词。

### K15 / M83 · R4 费用记录 E2 期一 REST 记账本（server · 2026-11-30，工作区未提交）

- **开工门禁答案原文**：龙哥「**全部确认，开工**」＝三条范围逐字确认（① R4 期一服务端实现 = `bl_expenses` 专用表 + REST 记账本，E2 通道、19 张 `SyncTable` 锁一概不碰；② 服务端遗留 9 项全部同批收口；③ 本节点不升版本，`3.5.0` 已由 K14 发出、版本字段零改动）。
- **节点 / 范围 / 写号**：K15「server E2 期一 REST 记账本 + 服务端遗留 9 项」，只改 server 仓；基线 HEAD `ef5ded3` / `develop`（K14 3.5.0 出仓 HEAD，未动）、`babylog-v3*` tag 0、其余六仓 dirty 全 0；M 号 **M83**（写前 grep 七仓 `PROGRESS.md`：六仓文档上限 M81、`M83`/`M84` 0 命中，第七仓 `M83` 仅第 4 行规则声明文本非占用 ⇒ 按 `36` §三 / `23A` §十三申报成立）。消费 `37` 号模型定稿 + `35` §八步骤 3 + `36` §4.2；`22`~`37` 归档原文与 `23` 正文未改一字。
- **交付（R4 主体，仅 server 仓）**：Flyway `V2.2.24__bl_expenses.sql`（`DECIMAL(10,2)` 三列金额＝全业务表首次定点小数、`child_id` 可空=全家、`deleted` 软删、审计四列、**无 version / server_updated_at 同步四件套**、不落 `receipt_attachment` / `size_snapshot`）；`BlExpense` 实体 + `BlExpenseMapper`（只继承 `BaseMapper`，不注册同步视图/StoreHandler）；`BabyLogErrorCode` 新增 `8480~8483`（写前全仓 grep 0 占用，采用 `37` 号建议值）；`expense` 垂直域 7 类（`ExpenseCategory` 12 品类 / `ExpenseMoney` 金额 String↔BigDecimal 纯函数 / `ExpenseSaveCmd`·`ExpensePageQuery` 入参 / `ExpenseVO` 出站 / `ExpenseService` / `BabyLogExpenseController` 5 端点）；app 侧类级 `@SaCheckLogin(type = StpAppUtil.TYPE)`、裸 token、`userId` 恒由 `LoginContext` 盖章、`ExpenseSaveCmd` 不暴露该字段。
- **契约落地**：E2 专用表 **不进 `SyncTable`、不参与 `/sync/changes`、不进 `/sync/push`、不进 outbox、不占 `/sync/*` 端点** ⇒ 19 张契约锁（`SyncTable` / `SyncViewRegistry` / `SyncCategory` 及 6 处 19 断言、iOS/TV 清单锁）源码与测试断言 `git diff` 全为空；读侧按 `SyncAccessScopeResolver.resolveAccess(userId).visibleUserIds()` 做 `user_id IN (...)`，详情/编辑/删除把「不存在」与「无权」统一收敛到 `8480` 避免枚举探测；软删由 `@TableLogic` 自动附加 `deleted=0` + `deleteById` 逻辑删，不经同步链路、不手写 version+1；金额 Q9 = DDL `DECIMAL(10,2)` + 实体 `BigDecimal` + DTO/VO `String`，`ROUND_HALF_UP` 到 2 位、`toPlainString()` 防科学计数法，JSON 字面为带引号字符串；Long 全字符串由全局 `WriteLongAsString` 承接（`BigDecimal` 不被其覆盖，故显式转换）；12 品类严格枚举名校验（8481），金额/时间校验 8482/8483；分页复用 `PageQuery`+`PageUtils.toMpPage()`+`PageResult`，排序 `purchased_at DESC, id ASC` 全用 `orderBy` 方法、无末尾 SQL 追加方法字面串（A10 连注释也扫）。
- **新增测试（5 类 30 例）**：`ExpenseMoneyTest` 5（2 位精度 / `0.1+0.2=0.30` 无浮点尾差 / 上限 / 非法串 / null）、`ExpenseJsonContractTest` 3（金额带引号字符串、Long 字符串、null 键缺省、反序列化回 String/Long）、`ExpenseServiceTest` 13（盖章且 Cmd 无 userId 字段、12 品类、8481/8482/8483、`visibleUserIds` 过滤、软删、编辑不改归属、不存在/无权统一 8480、child_id 可空）、`ExpenseContractLockTest` 6（DDL 逐列比对、8480~8483、12 品类、`SyncTable.values()`/`syncSpecs()` 恰 19 且不含 `bl_expenses`、类级登录与 5 端点）、`ExpenseH2PrecisionTest` 3（H2 镜像 DDL 精度、`user_id NOT NULL` 拒 NULL、软删读侧过滤）。
- **验证（真跑，逐条带数字）**：① `mvn -o -f <server>/pom.xml clean install -DskipTests` → **BUILD SUCCESS**，Reactor Summary 全模块 SUCCESS（含 `babylog-plugin-biz`），Total time 33.642 s；② `-pl :babylog-plugin-biz test` **首次 391 例 1 error**（`ExpenseServiceTest.rejectsInvalidCategoryWith8481` 用 `List.of(..., null)` 不允许 null 元素 → 构造即 NPE），改 `Arrays.asList(...)` 后重跑 → **391/391、0 failures / 0 errors / 0 skipped、BUILD SUCCESS**（既有 361 零回归 + 新增 30 全过）；③ `-pl :babylog-admin-server -am -Dtest=P0ArchitectureTest -Dsurefire.failIfNoSpecifiedTests=false test` → **24/24、BUILD SUCCESS**（A8 表前缀 `bl_` / A10 无末尾追加方法字面串 / A11 类级鉴权 / C1-C2 跨插件全绿）；④ 静态扫描：expense 目录 `.last(` 0 命中、版本字段与 19 张锁 `git diff` 空、`V2.2.24` 迁移文件恰 1 个（无重复版本号）；⑤ 收尾基线：server HEAD `ef5ded3` / `develop` / tag 0、dirty 明细 = 1 `M`（错误码）+ 5 `??`（R4 主体）全在白名单、其余六仓 dirty 全 0（**修正上一轮 `pivotos-ui` 路径笔误：ui 仓真实目录名是 `ui`**）。
- **未过 / 未做（如实登记，不隐藏、不写成通过）**：**服务端遗留 9 项未在本节点落任何代码**。逐项复核归档原始口径后确认 9/9 项均无已拍板的「改成什么」目标态：① 菜单权限 `babylog:media:list/adjust` 三处＝`media-endpoints-M69.md:50` / `kb-endpoints-M76.md:187` / `AdminMediaController.java:33` 明写「本节点不新增权限字符」（跨节点配套，且新增需菜单 SQL 与权限字符逐字对应、`V2.2.24` 已被占用）② `GET /media/quota` 鉴权张力无目标态 ③ 通知端点未入权限契约测试＝`AdminControllerPermissionContractTest:32-37` 硬编码 5 个 **sys** controller、M71 明写「本节点不涉管理端」，app controller 不宜塞入 ④ 5022 vs 5020 口径差＝`AiErrorMapper.java:10-19` 现状把「base-url 不可达」归 5022、M73 写「`09` R 字面 5020，**如要合并改一行**」⇒ 合并与否须龙哥拍板 ⑤ 周报 stats 不含医疗类＝`WeeklyReportAggregator.java:90` 有 MEDICAL 可读分类但 5 张聚合表不含医疗记录表、M73 写「若要展示**再扩**」⑥ 退出家庭不拆回个人额度＝M73「**只登记**」⑦ `POST /notice/events` 限流＝M71 移交 **K9 采集侧** ⑧ `IConfigFacade`＝`AiQuotaConfigReader.java:15,24` / `kb-endpoints-M76.md:118,121` 明写「**架构欠账**·拆库后补」⑨ KB 空库＝`kb-store.json` 两路径在、M76 明写「上游灌入走 `/ai/kb/doc`、本节点不改上游」⇒ 环境依赖。**口径冲突**：任务书「9 项全部同批收口」＝归本批处理，但归档原始口径全为「只登记 / 移交 / 待拍板 / 环境依赖 / 架构欠账」；本节点按 `23` §2.2 不自行裁定、不擅自改代码、不改成通过，逐项复核登记后**交回龙哥在综合验收时一句话裁定**（甲＝按登记收口结案；乙＝指定哪几项改成代码并给目标态，届时须避开重复 `V2.2.24`、并同步权限契约测试）。dev 18080 冒烟未跑（本机无库环境，按 K2~K10 先例如实登记、不阻塞验收）。
- **边界 / 红线**：本节点**不升版本**（`3.5.0` 由 K14 发出，版本字段 diff 为空）；四端 Android/iOS/Mini/TV 与 ui 管理端零改动（Q5/Q6/E7 全归 K16）；不碰 19 张 `SyncTable` 锁的任何源码与测试断言；不改 `22`~`37` 归档原文与 `23` 正文；不改 `.workbuddy/memory/MEMORY.md`（白名单不含，磁盘已是 50 行压缩版、注入截断为旧缓存）；不 commit / push / merge / 打 tag / 出包 / 部署 / 起 18080 / 跑跨端冒烟；不填 `23A` 验收两列、不自行判定验收、**不生成 K16 提示词**。
- **状态**：`23A` K15 行状态列＝`待验收`（枚举值），遗留列已注明「带未过项：9 项待裁定」；四问报告后即停，等龙哥综合验收；通过后主会话才按 `23` §2.5 生成 K16 提示词。

### K15 / M83 补遗 · 服务端遗留 9 项处置（server · 2026-12-01，工作区未提交）

- **触发**：龙哥对上章四问报告的「9 项待裁定」回复「**服务端遗留 9 项 现在处理掉**」。本章为文末追加，**上章原文一字不改**；按证据把 9 项全部转为明确终态，不再留挂账。仍守同一门禁三条（只改 server、不升版本、四端/ui 零改动），M 号沿用 M83（同批次补遗，不新申报）。
- **关键判断**：① 与 ② 同源 —— `babylog:media:list` 在 server 侧一直无 handler 归属，根因就是管理端缺 sys 体系读端点；补一个只读 `GET /quota` 可一次闭环两项，且不动四端/ui。逐项精查另确认：④ 的「口径差」经考据**不成立**（`09` R 原文只要求未配 Key→5020，现状已满足）；⑤⑧⑨ 硬改会触四端 / A1-A2-C1 / 把正确行为误判为缺陷，故给正式归口而非半成品代码。
- **落代码 4 项（仅 server 仓）**：
  - **① 菜单权限三处**：新建 `V2.2.25__babylog_media_menu.sql`（号段 5070 C / 5071 F / 5072 F，写前全仓 SQL grep `5070` 段 0 命中；`INSERT IGNORE INTO sys_menu` 14 列照 `V2.2.9`/`V2.2.15` 先例；perms 逐字 = ui `mediaQuota/index.vue` 已登记的 `babylog:media:list` / `babylog:media:adjust`；component 逐字 `babylog/mediaQuota/index`；super_admin 通配无需 `sys_role_menu`；**不重复 `V2.2.24`**）。`AdminMediaController` 5 个 handler 补方法级 `@SaCheckPermission(type = StpSysUtil.TYPE)`，只复用这 2 个字符（`quota`/`backends`→`:list`，`adjust`/`runRetention`/`migrate`→`:adjust`），类级 sys 登录保留（A11 不破）。**语义变化如实登记**：非 super_admin 的 sys 角色此后需被授予这两个菜单权限方可调用，与 ui 按钮显隐对齐。
  - **② `/media/quota` 鉴权张力（服务端侧就位）**：新增 sys 体系 `GET /babylog/media/quota`，使 `:list` 有真实归属；`MediaQuotaService.peek(childId)` **只读不惰性建行**（行不存在按默认初始容量组装内存视图，id/userId 缺省不输出），避免 sys 登录态 `LoginContext.getUserId()` 写进 `bl_media_quota.user_id` 污染 App 侧 `visibleUserIds` 归属。App 端点 `GET /app/babylog/media/quota` 一行未改（四端依赖）；ui 读 URL 从 app 前缀切到管理端前缀属 **K16**（本节点不碰 ui，不制造孤儿端点）。
  - **③ 通知端点未入权限契约测试**：新建独立 `NoticeControllerAuthContractTest`（app 类级 `@SaCheckLogin(StpAppUtil.TYPE)` + 3 端点路径 `/events`/`/changes`/`/{id}/confirm` + 无方法级权限字符 + 防空转断言 3）。**不塞进** `AdminControllerPermissionContractTest`（其 Javadoc 锁「/babylog/** 每 handler 都有 sys 权限字符」，app controller 强塞必红且改变既有 5 controller/17 handler 口径）。
  - **④ 5022 vs 5020 口径差**：**考据结论＝现状即终态，不合并**。`09-迭代开发流程与提示词.md:271` 唯一错误码字面是「AI 未配 Key 时优雅降级（5020）」，全文无 base-url / 5022 / 打不通；M73:46 的「`09` R 字面 base-url 不可达→5020」是转述推论，不是上游原文。现状 `AiErrorMapper` 已把 5020/5022 都收敛到 5020，M73:41 已拍板「配了但打不通→5022」；合并会推翻已拍板口径、丢「可重试 vs 不可重试」分支、让 Android/iOS 双码文案成死码（四端清理归 K16）。故**不改一行生产代码**，以 `AiErrorMapperContractTest` 钉死三类映射（5020/5022→5020、5003→5022、8460 原样透传）+ 枚举语义，今后合并须先经拍板并同步四端。
- **正式结案 / 归口 5 项（不改代码，逐项带证据）**：⑤ **周报 stats 补医疗类**＝`WeeklyReportAggregator` 5 张聚合表不含医疗表，`AiWeeklyReportVO.Stats` 无医疗字段；目标态需产品先定字段清单 + 医疗文案合规口径 + 四端 Stats VO/UI（K15 红线禁改四端）⇒ **归 K16**，不做半成品。⑥ **退出家庭不拆回个人额度**＝M73:46「只登记」，是家庭共享计次（`scope_key=F:<family_id>`）的刻意设计、非缺陷 ⇒ **结案**。⑦ **`POST /notice/events` 限流**＝M71 明写移交，该端点是 K4 接收侧验证入口（零画面），限流须与真实事件点一并设计 ⇒ **归 K9 采集侧**。⑧ **`IConfigFacade`**＝`AiQuotaConfigReader.java:12-25` / `kb-endpoints-M76.md:117-122` 明写「架构欠账·微服务拆库后补」；触发条件未发生，现状 `JdbcTemplate` 单表只读 `sys_config` 语义安全（`sys_config` 是全局共享表）且有 `BabyLogKbQaServiceTest` 覆盖，此时补契约反而主动踩 ArchUnit A1/A2/C1 ⇒ **归微服务拆库批次**。⑨ **KB 空库**＝`kb-store.json` 两路径均为 3 字节 `{}`，但这是 M76 红线三「不允许裸生成」的**正确降级**、不是缺陷：`BabyLogKbQaService.java:105-107` 零引用即返回 `KbAnswerVO.empty()`（degraded=1、模型零调用、额度零预占），已有 `BabyLogKbQaServiceTest#noCitationsMeansNoModelCallAndNoQuotaReserve` 六断言覆盖；上游灌入走 `/ai/kb/doc` ⇒ **归龙哥库环境**。
- **新增测试 3 类 11 例**：`MediaAdminPermissionContractTest` 4（菜单三行/两字符逐字、5 handler sys 权限字符全覆盖、App 端点保持 app-user 无 sys 字符、只读端点 + 19 张锁未动）、`NoticeControllerAuthContractTest` 3、`AiErrorMapperContractTest` 4。
- **验证（真跑，逐条带数字）**：① `mvn -o -f <server>/pom.xml clean install -DskipTests` → **BUILD SUCCESS**，全 reactor SUCCESS，Total time 30.769 s；② `-pl :babylog-plugin-biz test` → **402/402，0 failures / 0 errors / 0 skipped，BUILD SUCCESS**（既有 391 零回归 + 新增 11）。首次 402 例 1 failure：`MediaAdminPermissionContractTest.menuSql...` 的 `doesNotContain("bl_expenses")` 被**自己写的 SQL 契约头注释**里该字样误伤（与上章 `ExpenseContractLockTest` 同类坑），改为只检查非 `--` 注释的执行行后重跑全绿，**已修复、非未过项**；③ `-pl :babylog-admin-server -am -Dtest=P0ArchitectureTest -Dsurefire.failIfNoSpecifiedTests=false test` → **24/24，BUILD SUCCESS**（A8 `bl_` / A10 / A11 / C1-C2 全绿）。首次 24 例 1 error：`NoClassDefFoundError: com/babylog/ai/api/tool/AiToolMeta`（A9B 规则反射），经查 `AiToolMeta.class` 在 19:45 首跑时尚未被 `-am` 编译进 `ai-api/target/classes`、19:46 生成后单独重跑即 24/24，属 `-am` 编译时序、**与本批代码无关**，如实登记不隐藏；④ 静态扫描：本批新增/改动文件 `.last(` 0 命中、19 张锁/同步端点/版本字段 `git diff` 全空、`V2.2.24` 与 `V2.2.25` 迁移文件各恰 1 个、六仓 dirty 全 0、HEAD `ef5ded3`/`develop`/`babylog-v3*` tag 0。
- **边界 / 红线**：仍不升版本（`3.5.0` 字段 diff 空）、四端 Android/iOS/Mini/TV 与 ui 管理端零改动（Q5/Q6/E7 全归 K16）、不碰 19 张 `SyncTable` 锁的任何源码与断言、不改 `22`~`37` 归档原文与 `23` 正文、不改 `media-endpoints-M69.md`/`kb-endpoints-M76.md`/`ai-endpoints-M73.md` 端点文档原文（其中「本节点不新增权限字符」是 K3/M69 历史陈述，按归档纪律保留，本补遗章即其后续落地说明）、不改 `MEMORY.md`；不 commit / push / merge / 打 tag / 出包 / 部署 / 起 18080 / 跑跨端冒烟；不填 `23A` 验收两列、不自行判定验收、**不生成 K16 提示词**。
- **状态**：`23A` K15 行遗留列 ④ 已由「9 项待裁定」改写为「9 项已逐项处置」，状态列仍 `待验收`、验收结论列仍 `—`；四问报告（补遗版）后即停，等龙哥综合验收；通过后主会话才按 `23` §2.5 生成 K16 提示词。

### K16 / M84 · R4 费用记账本（server 第二批 · 2026-12-02 K17 补登）

> **补登说明**：本仓 `PROGRESS.md` / `CHANGELOG.md` 在 K16 节点是 K15 未提交的 `M` 文件，按零叠改纪律未追加；K17 批次收口按门禁⑤「**两批＋M84并入批1**」补登，M 号沿用 K16 的 **M84**、不新申报。本章为纯文末追加，上文 K15 / M83 两章原文一字未改。

- **交付（server 侧 K16，15 项）**：Q6 内置产品 `POST /babylog/product`（`babylog:product:add` + `V2.2.26` 菜单 + 同步视图绕墓碑在 31~90 段分配 id）；新包 `com.babylog.biz.adminexpense` 的 sys 侧只读 `AdminExpenseController`（类级 sys 登录、零方法级权限、仅 2 个 GET、`V2.2.27` 菜单复用 `babylog:admin:list`、`V2.2.28` 解封）；周报 MEDICAL 5 字段（`AiWeeklyReportVO.Stats` + `WeeklyReportAggregator` 4 张医疗表 + `BabyLogAiService` 拼硬数字，`attachments` 因无 `child_id` 有意不计入）；`V2.2.26`~`V2.2.28` 三份迁移；`AdminExpensePermissionContractTest`(7) / `AdminExpenseServiceTest`(5) / `WeeklyReportAggregatorTest`(4) 等测试。
- **验证（K16 当期真跑 + K17 本轮复核）**：server biz **422/422**（K17 本轮真跑 `-pl :babylog-plugin-biz test`，0 failures / 0 errors / BUILD SUCCESS）；P0 ArchUnit **19/19**（模块 24/24）；契约锁 `SyncTable` 19 / `SYNC_SPECS` 19 / `bl_expenses` 未进 `SyncTable`；Q9 `DECIMAL(10,2)` + `ExpenseH2PrecisionTest` 3 例、`ExpenseJsonContractTest` 3 例均本轮真跑通过。
- **零叠改 / 分批**：server 工作区 29 项 = **K15 未提交 14** + **K16 本节点 15**，K15 的 `expense/` 整目录原样未动；批1 = K15 14 项 + 本章（M84 补登）+ K17 收口段，批2 = K16 15 项，逐路径精确 `git add` + 严格断言暂存区 == 批次清单，**绝不 `git add -A`**。
- **边界**：`3.5.0` 本批一次升、链内 K15~K17 不逐节点升，本节点不升版本；19 张同步表契约锁零改动；`bl_expenses` 不进 `SyncTable` / 不参与 `/sync/changes`；不改 `22`~`37` 归档原文与 `23` 正文。

### K17 · 3.5.0 批次收口（server · 2026-12-02 · 不写 M 号）

> 收口节点零业务代码改动，照 K12 / K13 / K14 先例**不占 M 批次**；M 上限 **M84**（K16 占），本节点不新申报、不升版本（`3.5.0` 本批一次升）。本章为纯文末追加，上文历史原文一字未改。

- **门禁 6 项答案原文（龙哥开工拍板）**：① **现在就推 12 远端**；② **两批＋M84并入批1**；③ **开工先改回2处**（09:22 test 打包临时地址 Mini `utils/config.js` / iOS `HTTPClient.swift`，已逐字节改回 develop HEAD、`cmp` 一致、`git diff` 空）；④ **留到V3统一发布收口**（`35` §八步骤 7 与 `26` #3 口径差以 `26` #3 优先，本节点不出包）；⑤ **两批＋M84并入批1**（server `PROGRESS.md` / `CHANGELOG.md` 的 M84 段并入批1）；⑥ **保持不动**（master 只登记、不合并、不 push）。新增⑦ 两处临时地址处置并入③。
- **本仓动作**：批1 = K15 未提交 14 项 + 本仓 M84 补登段 + K17 收口段；批2 = K16 本节点 15 项。两段严格分批、绝不混批；本段并入批1。
- **提交纪律**：逐路径精确 `git add` + 严格断言「暂存区 == 批次清单」，**绝不 `git add -A` / `git add .`**；K15 未提交 14 行与 K16 本节点 15 行严格分批；只推 develop 双远端 FF（显式 URL、GitHub 走 `ssh://git@ssh.github.com:443`）、零强推、master 不动、`upstream` 禁推、失败不重试不换通道、零 tag / 零部署 / 零对外发布；`35` §八步骤 7「七仓 0 剩余」。
- **验证（K17 本轮真跑）**：server biz **422/422**（0 failures / 0 errors / BUILD SUCCESS）；契约锁 `SyncTable` 19 / `SYNC_SPECS` 19 / `hasSize(19)` 9 文件 / `bl_expenses` 未进 `SyncTable`；Q9 `DECIMAL(10,2)` + 各端整数分定点；隐私双开关默认关（Mini `allowed:false` ×3 / TV `cloudSyncEnabled=false`）；8480~8483 在 server / Android / iOS / TV / Mini 各 4 条逐字一致；端点 app `/app/babylog/expense` + sys `/babylog/expense` 一致；版本残留 M85+ 0 / 旧 3.4.x 0 / 3.5.0 不升；域名反扫业务源码零测试域名污染（命中全为历史文档 / 注释 / 既有 dev 脚本）；Mini 自测 **13/13 + 8/8 + 12/12 + 17/17 + 主包 515.8 KiB / 134 文件 PASS**。ui / Android / iOS / TV 编译与单测**沿用 K16 收口当期真跑结果且 K17 代码零改动**（ui typecheck 5/5、Android 12/12·全量 582、iOS BUILD SUCCEEDED·14/14、TV 13/13·全量 256/256），注明口径、不伪造重跑。
- **未过 / 移交（如实登记，不写成通过）**：ui 全仓 `pnpm lint` 30482 errors、`babylog-starter-job` 3 个 `RetentionJobWiringGuardTest`、iOS 2 个离屏渲染测试（均为既有基线债，只登记不修）；环境依赖冒烟 dev 18080 / COS / xxl-job / K4 五项构造事件 / K5 AI 冒烟按 K2~K16 先例移交龙哥库环境补跑；门禁甲 master 合并方式 / 残留 worktree / `upstream` 禁推 / 硬件支线 K11 / 采集侧整机（K17 验收后另立、不预占号）照单携带。
- **状态**：待龙哥综合验收；`23A` K17 行只填 5 列（状态 `待验收` / 会话日期 / M 号 / 基线 HEAD / 遗留与移交），验收两列留 `—`；四问报告后即停，不生成 K18 及以后任何提示词。


---

## 链 C · 层 2 · ① server 前置节点（M86 · 2026-12-04）

- **节点**：链 C 独立号段前缀 `C1~`（Q2A；具体编号由主会话在 `23A` §一 补行时确定，本会话不自行宣告）；序列结构表 ①「先单开一个 server 侧前置节点做完再进 ui 端节点」（Q3B）。
- **门禁 / 开工前置确认**：第一道开工门禁已闭合（`23A` §23.7~§23.10）。龙哥 12-04 08:10 三项确认 = ① 升 **3.6.0、跳过 3.5.2**；② 环境未恢复、四步真冒烟登记为环境依赖；③ 撞号评估「照此继续，不停」。
- **M 号**：**M86**。写号前真跑 grep 六仓 + 第七仓 `PROGRESS.md`：六仓各 1 处 `M85` 均为 K17「版本残留 M85+ 0」自指噪声、非占用，`M86+ = 0`，第七仓 `BabyLog-Sentinel` 无 `PROGRESS.md` ⇒ 申报成立；M 上限由 `M85` 推进为 `M86`，后续链内节点从 `M87` 起。
- **基线 HEAD**（开工实读、未 commit）：server `678c669` / Android `fb3a2df` / iOS `b700115` / Mini `ee2c3d0` / TV `0338f83` / ui `b9d8c35`；六仓全 `develop`、`staged=0`、`tag@HEAD=0`。
- **三项交付物**：① `40` 号文末追加 §十五（原文 367 行零编辑，按 §十 三列体例登记「`39` §11.1 ① 单一路径」「`40` §五 仅 GET+PUT 两方法」被取代范围 + 撞号实读评估 + 落地边界）；② server 新增 `AdminAppearancePrefController`（类级 `@SaCheckLogin(StpSysUtil.TYPE)`、管理端前缀 `/babylog/appearance-pref`、复用同一 `AppearancePrefService` 与 `bl_appearance_pref` 同表、`user_id` 存 sys userId、GET 无行/脏值降级 A × SYSTEM 且不落库、PUT 两字段必填整条覆盖、非法枚举 `1001`、未认证 `1002`、不带尾斜杠、零方法级权限字符）；③ 新增 `AppearancePrefSysControllerContractTest`（10 条）+ 契约锁断言。
- **版本**：按龙哥确认**一次升完** `3.5.1 → 3.6.0`（跳过 3.5.2）：server **56** 处 pom `<version>`、ui **6** 个 `package.json`、Android `versionName 3.6.0 / versionCode 11→12`、TV `versionName 3.6.0 / versionCode 7→8`、iOS `BabyLog.xcodeproj/project.xcproj` 三处 `MARKETING_VERSION=3.6.0`（`CURRENT_PROJECT_VERSION` 恒 1 不动）、Mini `APP_VERSION=3.6.0`、六仓 `CHANGELOG.md` 各追加 `## [3.6.0]` 段；后续 ②~⑥ 不再逐端升（`40` §十一 第 1 条）。`babylog-dependencies/pom.xml` 的 mybatis-plus `3.5.17/3.5.15` 与 ui `pnpm-lock.yaml` 的 `diagram-js-direct-editing@3.5.1` 为第三方版本，精确标签替换、零误伤。
- **验证（本节点真跑，逐条带数字）**：Maven reactor `clean install -DskipTests` **BUILD SUCCESS**（3.6.0，`.m2` 产出 `babylog-plugin-biz-3.6.0.jar` 且含 `AdminAppearancePrefController.class`）；server biz **456/0/0/0**（基线 446 + 新增 10；`AppearancePrefSysControllerContractTest` `tests=10 errors=0 skipped=0 failures=0`）；ArchUnit `P0ArchitectureTest` **24/0/0/0**（5 `@ArchTest` + 19 `@Test`，admin-server 模块合计 54/0/0/0，新增 sys Controller 过 A11、`ANONYMOUS_ENDPOINTS` 无需新增登记）；`SyncTable.values()` **19** / `SyncViewRegistry.syncSpecs()` **19**（契约锁断言仍 19）；app 侧 `BabyLogAppearancePrefController.java` `git diff` **0 行**；`AppearancePrefH2Test.java` `git diff` **0 行**（同一张表、夹具无需改）；`40` 前 367 行章节锚点逐字未动（§十 286 / §十一 303 / §十四 338 / 14.3 362 / 第 367 行原文），仅文末新增 §十五；server 仓未跟踪文件仅 2 个新 java（Controller + 测试）。
- **撞号评估（实读结论，不改写终裁）**：`StpSysUtil.TYPE="sys-user"` / `StpAppUtil.TYPE="app-user"` 两套 `StpLogic` 隔离的是 Token / 会话 / 登录态，底层 userId **同源 `sys_user.id` 单一雪花序列**（App 端 `UserAccountLocalFacade.createAccount()` 写入的也是 `SysUser`）；同一自然人两端 `user_id` 相同、`UNIQUE(user_id)` 下天然共享 `bl_appearance_pref` 同一行（最后写入胜，`40` §6.2），不会撞到无关第三人；本表按单账号读、不走 `visibleUserIds`，不存在 `AdminMediaController` 先例的归属污染面 ⇒ **不要求改表结构（不加命名空间列）、不要求改 `40` §14.2 乙口径**，按原口径实现；该结论经龙哥「照此继续，不停」确认。
- **Q4B (g) 重判（如实登记，不自行裁定、不做形式消项）**：取乙后后台 ui 不再走 `40` §十四 甲 的 sys-user「吞 1002、同步永久不生效」降级；12-03 日志 202 行「四端」= TV / Android / iOS / Mini（app-user 原生端），后台 ui 单列「sys-user 取甲」。⇒ (g) 前半「四端 1002 路径分叉是否均符合 U2 原意」**前提未变**（本节点零六端源码改动），结论沿用上一节点如实登记、不写成通过；后半「是否均未横移 `40` §十四 降级」因取乙后该降级不再在后台端发生，比较基准消失、**前提已变**，需龙哥重新定性。本节点只登记「已触发重判 + 前提分析」，**结论留龙哥综合验收裁定**。
- **未过 / 遗留（如实登记，不写成通过、不随本节点自动关闭）**：dev 18080 / `10.0.0.7:3306` 未恢复（`http_code=000`、`curl_exit=7`、监听 0 行、MySQL CLOSED/UNREACHABLE），四步真冒烟未跑、登记为环境依赖；Mini `tests/appearance-pref-selftest.js` 真跑 **15 passed + 1 FAIL**（`APP_VERSION 为 3.5.x 语义化版本` 正则，由 3.6.0 升级直接触发、**非代码回归**；本节点严守「零 Mini 源码改动」，未改测试正则，留待 ③ Mini 端节点放宽为 `\d+\.\d+\.\d+`，也符合其注释「不钉死具体值」原意）；`23A` §一 链 C 表行按 Q2A 仍由主会话补（本会话不建行、不自行宣告编号、「已验收 / 验收结论」两列不填、§三 不追加流水），本行 5 列候选值见四问报告；§23.5 遗留与 §23.10 未消项按 `23` §2.4 第三行默认并入后续节点；Q5B 硬边界（02 §7.7 页面 ID 表修订归后续 ui 端节点、`01` §9 不可动清单零改动）照带不触碰。
- **边界**：零 ui / Mini / TV / Android / iOS / Mac 源码改动（版本字段白名单除外）；`V2.2.29` 表结构 / 不加列 / 不进 `SyncTable`；19 张 `SyncTable` 契约锁零改动；零真机验证 / 零模拟器代跑 / 零出包 / 零部署 / 零 tag / 零强推 / 未推 upstream / master 未动；`server application-test.yml`（Q4 有意 dirty）与 Android `?? .kotlin/` 为 §23.9 显式排除项，保留工作区、不回滚 / 不暂存 / 不进 commit；commit + push 时点归龙哥一句话（`40` §十三 / `26` #4「便可」授权而非强制），本会话未执行任何 git 写操作。
- **状态**：龙哥 2026-12-04 08:31「**验收通过**」（按 `23` §2.4 第一行 = 综合验收通过，无打回、无附带条件；节点会话如实登记，非自行判定）。本会话为节点执行会话，`23A` 两列由主会话填；四问报告后即停、不生成 ②~⑥ 任何链内节点提示词、不自行裁定 (g) 与开工前置确认项。
