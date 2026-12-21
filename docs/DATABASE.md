# 数据库实施说明（DATABASE）

> 逻辑模型、字段约束、条件更新与托管归因的权威设计在 [ARCHITECTURE.md 第 4–5 节](./ARCHITECTURE.md#4-持久化模型)。本文是给 T004–T007 的实施清单，避免把设计规则复制成两份而产生漂移。T004–T007 已完成数据库管理器、迁移、领域模型与 Repository；业务服务尚未实现。

## 1. 基线

- 第一版只用 SQLite；**MySQL/MariaDB 不包含在 v1**，仅作为后续可能的数据库替换方向保留。Repository 接口应隔离 SQL 细节，但不得在 v1 提前实现第二套数据库。
- JDBC + 连接池（建议 HikariCP）；连接、事务与关闭由 `DatabaseManager` 管理；阻塞 JDBC 不在服务器主线程执行。
- 启用 `WAL`、`foreign_keys=ON`、合理 `busy_timeout`；金融记账建议 `synchronous=FULL`。写事务通过受控执行器串行提交，短事务内不做外部调用。
- 所有 UUID 使用统一文本格式；所有时间统一为 UTC epoch 毫秒；所有金额为整数 minor units，不使用 `REAL`/`FLOAT`/`double`。
- 所有相关数据库更改使用事务。额度变更必须用 SQL 条件更新并检查影响行数，不能先读后写。
- 当前实现（T004）：`database.file` 默认 `data/myvoucher.db`（相对 `plugins/myVoucher`），`database.busy-timeout-ms` 默认 `5000`；使用 HikariCP 单连接池、`WAL`、外键开启、`synchronous=FULL`。`DatabaseManager` 提供 `withConnection`、`inTransaction` 与幂等 `open/close`，不自行建表；插件在专用 `myVoucher-database` 线程异步打开，停服时等待关闭完成后释放。
- 当前实现（T005）：`MigrationManager` 启动数据库后按版本升序应用内置迁移；每个迁移的 DDL 与 `schema_version(version, applied_at)` 写入在同一个 SQLite 事务内，失败回滚该迁移。`schema_version` 历史必须是当前构建迁移列表的前缀，否则拒绝迁移。`SqlScriptSplitter` 忽略 SQL 注释并按引号安全拆分语句；不支持在迁移脚本中写触发器体等含裸分号的结构。迁移资源位于 `src/main/resources/db/migration/`，V001 创建全部逻辑表与索引。
- 当前实现（T007）：`dev.myvoucher.repository` 定义 `VoucherRepository`、`VoucherTransactionRepository`、`RedemptionClaimRepository`、`ExpiryRefundClaimRepository`、`EscrowRepository`、`TreasuryTransactionRepository`、`AuditEventRepository`、`VoucherTransferLogRepository`、`PluginSettingsRepository`，由 `dev.myvoucher.database` 的 `Sqlite*Repository` 实现；`SqliteRepositories.create(database)` 组装为 `Repositories`，插件只在迁移成功后暴露。领域补充 `VoucherTransaction`、`VoucherTransactionStep`、`TreasuryTransaction`、`AuditEvent`、`VoucherTransferLog` 及状态枚举。
- Repository 边界：`activateBatch` 在一个事务写入 ACTIVE 批次、奖励定义和初始 `escrow_items`/`escrow_currency`（货币总额 × 发行总数）；`reserveOneQuota` 只执行 ARCHITECTURE 中的条件 UPDATE 并返回是否恰改一行；`reserveQuotaAndOpenClaim` 在同一事务内扣额度并插入 OPEN claim（要求 REDEEM 交易头已存在，外键会检查）。`expireIfDue` 只改状态，`releaseItem`/`releaseCurrency` 以带余额下限的条件 UPDATE 释放托管，余额不足或精度不匹配返回 false。交易头只更新 `state`/`manual_retry_used`/`updated_at`/`error_code`，步骤只更新 `status`/`evidence`/`updated_at`；批次条款、奖励定义、审计事件和转让日志不提供通用删除/改写接口。

## 2. 表清单与归属

最终逻辑表与关键约束以 ARCHITECTURE 第 4.2 节为唯一来源，至少包含：

- `schema_version`：迁移版本。
- `voucher_batches`、`voucher_rewards`：批次条款与奖励包定义。
- `voucher_transactions`、`voucher_transaction_steps`：写前操作日志与步骤证据。
- `redemption_claims`、`expiry_refund_claims`：兑换奖励领取与到期待领取返还。
- `escrow_items`、`escrow_currency`：物品托管与货币托管负债。
- `treasury_transactions`：真实 Vault 财库的手续费收款证据（与托管分账）。
- `audit_events`：管理员收费设置、人工裁决、备份等不可变审计记录。
- `voucher_transfer_logs`：FREE 转让的尽力而为日志（`log_id`、发生时间、批次、发送者/接收者 UUID、正整数数量）；它不属于额度或所有权权威账本。
- `plugin_settings`：管理员命令修改并需要跨重启保留的运行时设置。

原草案中的 `CANCELLED` 状态与“取消交易”不进入最终表模型：批次只有 `ACTIVE`、`EXPIRED`，交易类型为 `ISSUE`、`REDEEM`、`EXPIRE`、`CLAIM` 等最终流程。`TRANSFER` 是物品交付便捷命令，不是额度交易，也不写入 `voucher_transactions` 状态机；其尽力而为日志存放在独立的 `voucher_transfer_logs`，写入失败或缺行不能用于判定额度、托管或兑换权。

发行在 `ACTIVATE_BATCH` 之前不向 `voucher_batches`、`voucher_rewards`、`escrow_items`、`escrow_currency` 写权威行；已扣物品/货币只保存在 `ISSUE` 的不可变快照与 `voucher_transaction_steps` 的写前证据中。`ACTIVATE_BATCH` 的单个 SQLite 事务同时插入 ACTIVE 批次、奖励定义与全额托管初始余额；发行失败补偿据此只需退回实物/货币并把发行交易标为失败，不会留下未生效的托管行。批次生效后的发券按每块不超过最大堆叠的确定性块记录为独立 `DELIVER_VOUCHERS:<chunk_no>` 步骤，全部块 `DONE` 才算完成。

## 3. 实施拆分

| 任务 | 内容 | 完成判据 |
| --- | --- | --- |
| T004 SQLite 管理器（已完成） | 数据库目录/文件管理、连接池、事务 API、关闭钩子 | 启动可打开数据库，停服后无遗留连接 |
| T005 迁移（已完成） | 按 `schema_version` 顺序执行 SQL 迁移，每个迁移在事务中 | 升级旧版不丢数据、失败可回滚、重复启动幂等 |
| T006 领域模型（已完成） | `VoucherBatch`、`RewardBundle`/`RewardItem`、`Money`、`BatchStatus` 等 | 不变量单元测试通过 |
| T007 Repository（已完成） | 批次、奖励、交易步骤、claim、escrow、treasury、审计、设置的持久化与查询 | 唯一约束、检查约束、条件扣减、事务回滚测试通过 |

## 4. 迁移与备份规则

- 每次 schema 变化增加一个新迁移版本；不得修改已发布迁移的历史含义，不得每次启动重建业务表。
- 迁移前创建一致性备份；迁移失败不把版本号推进到失败后的版本。
- 备份必须包含 SQLite 一致快照（WAL 安全），完成后做 `PRAGMA integrity_check`；恢复流程停服、校验 schema 版本后启动并扫描未完成交易。
- 备份、恢复与迁移的详细操作纪律见 [RECOVERY.md](./RECOVERY.md)，验收用例见 [TEST_PLAN.md](./TEST_PLAN.md) 第 4、10 节。

## 5. 待阶段 1 定稿的实现细节

T004/T005 已落地的具体 SQL、迁移资源及连接设置以对应代码与 V001 脚本为准；后续迁移新增表/列时必须递增版本，不得修改已发布迁移的语义。备份保留策略仍待阶段 6 细化。
