# myVoucher 架构设计（ARCHITECTURE）

> 状态：已确认。本文说明实现边界、数据模型、事务与恢复机制。产品规则以 [PRD.md](./PRD.md) 为准，用词以 [GLOSSARY.md](../GLOSSARY.md) 为准，难逆取舍记录在 [docs/adr](./adr)。

## 1. 约束与设计原则

### 1.1 技术基线

| 项目 | 决定 |
| --- | --- |
| 服务端 | Paper 26.4.1 |
| 语言与工具链 | Java 25，Gradle Kotlin DSL，单一 Gradle 工程，按 Java 包分模块 |
| 插件入口 | 传统 `plugin.yml`，`MyVoucherPlugin` 主类 |
| 持久化 | SQLite 首发，JDBC + 连接池（建议 HikariCP），显式迁移 |
| 经济 | 只通过 Vault API；Vault 与经济 Provider 是服务器运行环境依赖，不打包进 `myVoucher.jar`；验收先用 EssentialsX Economy |
| 兑换券标识 | Bukkit `PersistentDataContainer`（PDC）中的批次标识；只能用于识别，不能作为余额依据 |
| 自定义物品 | Oraxen、Nexo 为可选适配器；只用 `softdepend` 和各自公开 API，绝不成为硬依赖 |
| 测试 | JUnit Jupiter 6.1.3；MockBukkit 做命令/监听/流程测试；关键流程另做真实 Paper 26.4.1 服务器集成测试 |
| 版本控制 | Git；建议按阶段使用分支、验收后合并（见 [TASKS.md](./TASKS.md)） |

部署边界是**单个 Paper 服务器 + 本地 SQLite**。SQLite 本地文件不能充当多台子服务器共享的账本；跨服务器同步不在 v1 内。所有运行时状态必须能经受重启，不依赖只在内存里的队列作为唯一凭据。

插件入口沿用传统 `plugin.yml` 与 Bukkit 插件加载机制，不引入仍处于实验阶段的 Paper 新插件格式。

### 1.2 不可妥协的原则

1. **数据库权威**。批次条款、已兑换数、未兑换数、托管义务、手续费和领取记录只认数据库。物品数量、名称、Lore、PDC 中的额外信息都不具备账本权威。
2. **先担保，后生效**。任何批次变为 ACTIVE 前，托管资产必须真实、足额确认；任何券的消耗都必须与一个未兑换名额的扣减对应。
3. **不假设跨系统原子性**。SQLite 事务只能覆盖数据库自身。Vault 调用、背包修改、掉落实体生成都是外部副作用，必须通过“写前意图日志 + 步骤状态 + 幂等键 + 恢复”处理。
4. **不确定就不重放**。结果无法证明的外部步骤进入恢复待裁决；只有管理员显式裁决才能结案或授权一次补发/重试。
5. **金额精确**。账本与领域计算使用整数最小货币单位或 `BigDecimal`；Vault 的 `double` 只允许在适配器边界出现。
6. **只在正确线程操作游戏状态**。背包、实体、世界和 Bukkit/Paper 对象只在服务器主线程修改；阻塞的数据库工作不放在主线程。
7. **先改文档再改规则**。产品或架构规则要变，先更新 PRD/ADR/GLOSSARY，再改代码。

## 2. 组件与依赖方向

使用单一 Gradle 工程。Java 根包已经选定为 `dev.myvoucher`，之后保持稳定；下面用 `<root>` 表示。

```text
<root>/
├── MyVoucherPlugin
├── bootstrap/          插件启动、依赖检查、组件装配、关闭
├── config/             config.yml、可持久化设置、配置校验
├── i18n/               MessageService、MessageCatalog、LocaleResolver、MessageKey
├── command/            玩家与管理员命令、Tab 补全
├── listener/           右键兑换、交互防重、安全事件监听
├── service/            IssueService、RedeemService、TransferService、
│                       ExpiryService、ClaimService、FeeService、
│                       RecoveryService、AdminQueryService、BackupService
├── domain/             VoucherBatch、VoucherMode、BatchStatus、
│                       RewardBundle、RewardItem（ItemReward、CurrencyReward）、
│                       Money、EscrowObligation 等纯领域对象
├── repository/         批次、奖励、交易、领取、托管、财库、设置的接口
├── database/           DatabaseManager、连接池、迁移、SQLite Repository 实现
├── economy/            VaultEconomyProvider、TreasuryProvider、MoneyConverter
├── item/               VoucherItemFactory、VoucherItemValidator、
│                       ItemSerializer、物品往返校验
├── escrow/             托管分配、物品/货币记账
├── recovery/           步骤日志、启动扫描、恢复状态机、管理员裁决
├── integration/oraxen/ 可选适配
├── integration/nexo/   可选适配
└── util/
```

没有 `CancelService`；绑定是发行参数而不是发行后的操作。依赖方向固定为：

```text
command / listener ─▶ service ─▶ domain
                         │
                         ├────▶ repository（接口）
                         ├────▶ economy / item / escrow 的接口
                         └────▶ recovery 的事务步骤编排
infrastructure（SQLite、Vault、Paper、Oraxen、Nexo）实现接口
```

- 领域层不引用 Bukkit/Paper、Vault、JDBC 类型。
- Service 不直接拼 SQL；Repository 不修改背包，也不调用 Vault。
- `EscrowService`（放在 `escrow` 包）统一承担托管物品/货币占位的建立、确认交付后的释放、发行失败退回与到期返还的冲正记账；Issue、Redeem、Claim 服务通过它而不是直接改 `escrow_*` 行。
- Bukkit/Paper API 集中在监听器、物品适配、调度边界和小型平台适配类里。
- 不把业务逻辑堆进 `MyVoucherPlugin`。
- 不引入不必要的依赖；Oraxen/Nexo 不能变成必需依赖。

## 3. 领域模型

| 对象 | 含义与约束 |
| --- | --- |
| `VoucherBatch` | 批次聚合根。持有 `batch_id`、`issuer_uuid`、模式、绑定兑换人、单张奖励的引用、发行总数、已兑换数、未兑换数、`ACTIVE/EXPIRED`、创建时间、可选到期时间、货币精度快照。发行人、模式、绑定人、奖励、总数和到期时间不可变 |
| `RewardBundle` / `RewardItem` | 单张奖励。`RewardBundle` 非空；`RewardItem` 是 `ItemReward`（完整物品堆快照 + 可选来源元数据）或 `CurrencyReward`（整数最小货币单位）。同批共享同一定义 |
| `RedemptionClaim` | 一次成功兑换的完整奖励义务，以 `redemption_id` 唯一标识；每个 redemption_id 最多一行。保存交付进度与人工补发是否已用 |
| `ExpiryRefundClaim` | 批次到期后对发行人的待领取返还。每个到期且仍有未兑换余额的批次最多一行；无领取期限 |
| `EscrowObligation` | 某批次尚未交付的物品单位或货币金额。只在对兑换人/发行人的交付被确认后释放 |
| `Money` | 非负整数 minor units，附带该批次固定的 scale；禁止用 `double` 构造 |

批次状态只有 `ACTIVE`、`EXPIRED`；全部兑换完的批次可以保持 `ACTIVE` 且未兑换数为 0，到期时再进入 `EXPIRED`。没有发行人或管理员触发的 `CANCELLED` 状态。

T006 的 `dev.myvoucher.domain` 以不可变 record/不可变对象实现这些语义：`Money` 只接受非负整数 minor units 或十进制文本解析（`scale` 0–18），加减乘检查同 scale 与溢出；`RewardBundle` 非空且货币项使用同一 scale；`ItemReward` 对序列化字节做防御性拷贝；`VoucherBatch` 的 `redeemOne`/`expireIfDue` 只返回校验过的新快照，落库的额度变更仍由服务使用条件 SQL 更新完成，不能把快照方法当作持久化写路径。`EscrowObligation` 用密封接口区分物品单位义务与货币金额义务，允许为 0 表示已结清。

## 4. 持久化模型

### 4.1 约定

- UUID 统一用同一种文本格式（建议小写带连字符的 36 字符形式）存储，并有格式校验。
- 时间统一存 UTC epoch 毫秒；到期判断只用服务器同一个时钟源。
- 金额一律 `INTEGER` minor units，不使用 `REAL`/`FLOAT`。每个批次在发行时快照货币精度 `currency_scale`，旧批次不会因服务器精度配置改变而漂移。
- SQLite 建连时启用 `WAL`、`foreign_keys=ON`、合理的 `busy_timeout`；金融记账建议 `synchronous=FULL`。所有写事务通过受控执行器串行提交，事务内不等待主线程或 Vault 返回。
- `DatabaseManager` 使用 HikariCP 单连接池（SQLite 单写者）；配置项 `database.file` 默认 `data/myvoucher.db`（相对插件数据目录）、`database.busy-timeout-ms` 默认 5000。插件只能在专用数据库线程上调用阻塞 JDBC，启动时异步打开并在停服时等待连接池完全关闭。
- 显式迁移：`schema_version` 记录顺序版本；迁移在事务内执行，失败不半途升级。不得每次启动重建业务表。升级前应能备份。当前内置迁移为 `db/migration/V001__initial_schema.sql`，由 `MigrationManager` 在数据库打开后、对插件数据目录的数据库文件执行。
- 所有关键实体都有主键或唯一约束。对额度的修改必须用 SQL 条件更新并检查影响行数，不能“先读再写”。
- T007 的持久化边界：`repository` 包只声明接口与 `Repositories` 聚合，`database` 包的 `Sqlite*Repository` 持有 SQL；`MyVoucherPlugin.repositories()` 仅在迁移完成后非空。Service 负责跨步骤编排，Repository 提供单表持久化与必要的原子原语（激活批次、条件扣额度并建 claim、条件释放托管）；不得向 Service 暴露任意删除批次、改写奖励条款或篡改审计/转让日志的方法。

### 4.2 逻辑表

以下是逻辑模型；阶段 1 可以调整类型细节，但不能删掉语义上的唯一约束、检查约束和审计关联。

| 表 | 作用 | 关键约束 |
| --- | --- | --- |
| `schema_version` | 迁移版本 | 单行/主键版本；记录应用时间 |
| `voucher_batches` | 批次条款与数量 | 见下 |
| `voucher_rewards` | 单张奖励的奖励项，每批至少一行 | 主键 `(batch_id, line_no)`；ITEM 行有完整序列化物品，CURRENCY 行有正整数 `amount_minor`；二选一；批次生效后不可改 |
| `voucher_transactions` | 操作日志头：ISSUE、REDEEM、EXPIRE、CLAIM 等 | `txn_id` 主键；类型、状态、批次、操作者、时间、`manual_retry_used ∈ {0,1}`；REDEEM 的 `txn_id` 就是 `redemption_id` |
| `voucher_transaction_steps` | 每笔操作的写前步骤日志 | 主键 `(txn_id, step_no)`；步骤名、状态、证据/结果摘要、更新时间 |
| `redemption_claims` | 每次兑换的一份奖励领取 | `redemption_id` 主键/唯一；`batch_id`、`redeemer_uuid`、状态（`OPEN`/`DELIVERED`/`CLOSED`）、交付完成时间 |
| `expiry_refund_claims` | 到期后欠发行人的待领取返还 | `batch_id` 主键；发行人、应还数量快照、状态、创建/结清时间；不设过期时间 |
| `escrow_items` | 物品托管余额 | 按 `(batch_id, line_no)` 记 `outstanding_units >= 0`；初始为发行总数，只在确认交付后减少 |
| `escrow_currency` | 货币托管负债 | `batch_id` 主键，`outstanding_minor >= 0`；初始为每张货币总额 × 发行总数，只在确认交付后减少 |
| `treasury_transactions` | 手续费收款证据 | 与发行交易关联；记录发行人、金额 minor、财库类型/引用、Vault 请求与响应摘要、状态；只有确认到账才为 CONFIRMED |
| `audit_events` | 不可变审计记录 | 自增主键；时间、操作者 UUID、动作、目标交易/批次、原因、结果摘要；管理员裁决、收费设置、备份等必须写入 |
| `voucher_transfer_logs` | FREE 转让的尽力而为日志（非权威账本） | `log_id` 主键、`occurred_at`、`batch_id`、发送者 UUID、接收者 UUID、正整数 `quantity`。不参与额度、托管或所有权判定；写入失败不回滚物品交付，查询时必须标明可能缺失 |
| `plugin_settings` | 运行时持久设置 | 如手续费启用状态、每张手续费、财库选择；管理员命令改这里，重启后仍有效 |

`voucher_batches` 与 `escrow_*` 只保存**已生效发行**的权威行：只有在 `ACTIVATE_BATCH` 的同一个 SQLite 事务中才插入批次（ACTIVE）、奖励定义、`escrow_items` 初始单位数和 `escrow_currency` 初始余额。`ACTIVATE_BATCH` 之前，已扣除但尚未生效的发行投入只存在于 `ISSUE` 的不可变请求快照与 `voucher_transaction_steps` 的写前证据中，不能在权威托管表里提前出现半额余额；这样发行失败补偿直接依据步骤证据退回并把交易标 `FAILED`，不会遗留孤儿托管行。

#### `voucher_batches` 关键列

- `batch_id`（UUID，主键）、`issuance_txn_id`（唯一，关联发行操作）
- `issuer_uuid`、`mode`（`FREE`/`BOUND`）、`bound_uuid`（BOUND 必填，FREE 必须为空）
- `total_quantity > 0`、`redeemed_quantity >= 0`、`remaining_quantity >= 0`
- `status IN ('ACTIVE','EXPIRED')`
- `currency_scale >= 0`
- `created_at`、可空的 `expires_at`；设置时 `expires_at > created_at`
- 数据库检查约束：`remaining_quantity + redeemed_quantity = total_quantity`、`redeemed_quantity <= total_quantity`、模式与绑定人一致性

条件扣减的形态：

```sql
UPDATE voucher_batches
SET remaining_quantity = remaining_quantity - 1,
    redeemed_quantity  = redeemed_quantity + 1
WHERE batch_id = ?
  AND status = 'ACTIVE'
  AND remaining_quantity > 0
  AND (expires_at IS NULL OR expires_at > ?)
  AND (mode = 'FREE' OR bound_uuid = ?);
```

必须检查影响行数恰为 1；为 0 就拒绝本次兑换。扣减和插入 `redemption_claims` 在同一 SQLite 事务中提交。到期条件写进 SQL，保证即使后台到期任务延迟，到了 `expires_at` 也不能再兑。

#### 托管归因

`escrow_items.outstanding_units` 与 `escrow_currency.outstanding_minor` 是**尚未确认交付的总额**，不是“尚未兑换数 × 奖励”的简单别名：已占用名额但奖励还在交付/待裁决时，托管仍属于该 redeemer 的 claim。

在任一时刻，未交付托管必须能归因到以下三类义务之一：

1. 尚未兑换的 `remaining_quantity` 份奖励（批次到期后转为对发行人的待领取返还）；
2. 状态未完成的 `redemption_claims` 对应的奖励（每个 claim 一份完整奖励包）；
3. 尚未结清的 `expiry_refund_claims`。

因此到期时计算应返还给发行人的数量，要以到期事务中固定的 `remaining_quantity`（乘奖励包）为准，不能直接拿 `escrow_*` 总余额当作退款额——后者还可能含未交付的兑换 claim。每次确认交付后，相应 claim/义务与 escrow 余额在同一个 SQLite 事务中销账。

### 4.3 金额、精度与手续费表

- `voucher_batches.currency_scale` 在发行时写入，来自当时 Vault 经济插件声明的 `fractionalDigits()`；返回 `-1` 或管理员覆盖时才用配置值（默认 2）。旧批次固定使用自己的快照。
- `voucher_rewards.amount_minor`、`escrow_currency.outstanding_minor`、`treasury_transactions.amount_minor` 都是整数 minor units。配置文本按 `BigDecimal` 解析；小数位超过该精度、为负数或为零的无效金额直接拒绝，不舍入。
- 手续费记录与托管记录不共享余额字段；一笔手续费永远不能从 `escrow_currency` 扣，反之亦然。

## 5. 外部副作用日志与恢复

### 5.1 写前步骤日志

SQLite 与 Vault、背包之间没有共同事务，所以每个外部副作用都作为 `voucher_transaction_steps` 的一步：

```text
PENDING ──提交意图──▶ STARTED ──确认结果──▶ DONE
                          │
                          ├──明确失败且可证明无残留──▶ FAILED（随后按记录的补偿步骤处理）
                          └──崩溃/超时/无法证明结果──▶ RECOVERY_REQUIRED
```

强制规则：

1. 调用外部系统**之前**先持久化步骤为 `STARTED` 并提交；调用返回后把结果写入步骤；全部步骤在同一个记录下推进。
2. 步骤 `PENDING` 且之前步骤均 `DONE` 时，启动恢复可以用同一 `txn_id` 继续它——这是“未开始”的步骤，不是重试已发生的动作。
3. 步骤已是 `STARTED` 却没有持久化的结果（崩溃、超时、进程被杀、Vault 未返回可信结果），整笔交易进入 `RECOVERY_REQUIRED`。**不自动重放任何这样的步骤。**
4. 只有明确证明无效果时才能标 `FAILED`。已经发生的部分副作用只能按显式补偿步骤处理；补偿本身也是外部副作用，同样受本规则约束。
5. 恢复永远沿用原 `txn_id` / `redemption_id`，不得新建另一笔交易绕过唯一约束。已完成记录的任何重试都是空操作。
6. 启动扫描所有未终态交易。`COMPLETED` 不动；`FAILED` 只检查是否有未处理补偿；可继续的 `PENDING` 步按原流程推进；任何结果不明的 `STARTED` 步先标 `RECOVERY_REQUIRED`、记录证据并等待管理员命令。

`voucher_transactions.state` 用 `CREATED → IN_PROGRESS → COMPLETED`，异常分支为 `FAILED`、`RECOVERY_REQUIRED`。对 REDEEM，步骤日志投影出的业务里程碑为 `RESERVED → VOUCHER_CONSUMED → REWARD_PENDING → COMPLETED`；这些名字用于日志、管理员展示和测试，不再维护第二套可漂移的状态。

### 5.2 发行（ISSUE）

所有校验在任何资产动作之前完成：权限、条款、奖励可往返、Vault/精度、发行人是否实际持有来源物品、Vault 余额、手续费与财库是否可用。

逻辑步骤（已禁用的可选步骤记为 `SKIPPED`）：

1. **SNAPSHOT**：创建 `ISSUE` 操作并持久化不可变请求、预分配 `batch_id`、完整奖励快照、托管总量和手续费计算。此时无外部副作用。
2. **FEE_WITHDRAW**（若收费）：通过 Vault 从发行人扣除“每张手续费 × 发行总数”。这是独立步骤并记录响应与证据。
3. **FEE_TREASURY_DEPOSIT**：把扣除的手续费存入配置的真实财库；只有 Vault 确认财库入账后才生成/确认 `treasury_transactions` 的 CONFIRMED。两步都完成表示手续费已真实到账；若随后发行在当前交易中终止，按补偿冲正且不算最终收入。部分完成或不确定时进入补偿/恢复，不能当作收入。
4. **TAKE_ESCROW_ITEMS**：在主线程重新核对发行人来源物品未被移动；逐个奖励项扣除应付物品并保存往返校验过的完整快照及实际取走数量。**本步只把实际取走的物品证据写入 `voucher_transaction_steps`（及发行快照），不写 `escrow_items` 权威余额表**；批次尚未生效，这些物品尚不是可用余额。
5. **TAKE_ESCROW_CURRENCY**：通过 Vault 从发行人扣除“每张货币总额 × 发行总数”，确认后把响应证据和金额写入步骤记录；**此时不写 `escrow_currency` 权威余额表**。
6. **ACTIVATE_BATCH**：仅在物品与货币托管步骤都 `DONE` 后，用一个 SQLite 事务写入 `voucher_batches(ACTIVE)`、`voucher_rewards`、`escrow_items` 初始单位数（= 发行总数）和 `escrow_currency` 初始余额（= 每张货币总额 × 发行总数），并把发行交易推进到可发券状态。**这是发行的经济生效点**：从这一刻起批次已足额担保，手续费视为成功发行所得且不退，托管资产锁定，不能走发行失败退款。
7. **DELIVER_VOUCHERS（按块）**：批次生效后按 `total_quantity` 与兑换券物品最大堆叠数把发行总数拆成确定的多块（例如每块最多一个最大堆叠），每块是单独的写前步骤 `DELIVER_VOUCHERS:<chunk_no>`，记录块号、数量和所属范围。每个块在主线程原子地构造相应数量的兑换券并发给发行人——优先背包，放不下的作为普通掉落生成在发行人位置；入包或掉落实体生成确认后把该块标 `DONE`，并在证据中记录实际数量与入包/掉落结果。已 `DONE` 的块永不重发；所有块都 `DONE` 后才把 `ISSUE` 标 `COMPLETED`。

每一步的意图都在执行前落盘；先扣费、再物品、再货币、再激活，最后分块发券。未到 `ACTIVATE_BATCH` 的失败按下一小节补偿；已生效后的发券问题只能推进剩余 `PENDING` 块或按 5.7 处理不确定块，不能留下没有足额托管的 ACTIVE 批次，也不能把未生效发行当成功。

#### 发行未生效前的失败补偿

补偿只针对 **`ACTIVATE_BATCH` 尚未提交**的发行：此时没有生效批次，也没有任何有效兑换券或领取 claim；`escrow_items`/`escrow_currency` 的权威行尚未建立，已扣物品与货币只是步骤快照中的待生效投入。确定失败后，在原 `ISSUE` 交易下按**后发生先冲回**的顺序追加补偿步骤（每一步仍是写前记录的外部副作用）：

1. **已从发行人扣除的货币投入**：按步骤证据已确认扣除的金额对发行人 `depositPlayer`；响应确认后只更新补偿步骤证据。不能只改数据库却不真实退回。
2. **已取走的物品投入**：把步骤证据证明已经从发行人扣除的物品项按完整快照退回发行人（背包优先，溢出为发行人位置的普通掉落）；确认退回后把补偿步骤标 `DONE`。尚未开始的物品扣除步骤不得再执行。
3. **手续费冲正**：若只完成了从发行人扣款、尚未向财库入账，则把已扣金额退回发行人。若手续费已确认存入真实财库账户，则从该真实财库账户扣回等额（银行用对应 `bankWithdraw`，财库玩家账户用 `withdrawPlayer`）再存回发行人；在 `treasury_transactions` 记录冲正证据，手续费不得记为已收收入。
4. **收尾**：以上补偿全部 `DONE` 后，才把 `ISSUE` 交易标为 `FAILED`。权威的 `voucher_batches`、`voucher_rewards`、`escrow_items`、`escrow_currency` 从未写入（或随同一 SQLite 事务未提交），因此无需也不得再清零一份不存在的生效托管；不发放兑换券、不创建 claim、不产生可兑换额度。相关 `treasury_transactions` 标为已冲正或未收入。
5. **补偿不确定**：任何退回、财库扣回或入账结果不明，整笔交易进入 `RECOVERY_REQUIRED`，按 5.7 由管理员裁决。若财库账户余额不足导致无法扣回，也不能从其他托管资产垫付；手续费保持“未生效发行、未收入”并等待恢复。管理员只能确认已生效或授权一次重试，不能直接把未生效发行的手续费记为收入。

`ACTIVATE_BATCH` 是发行的经济生效点：一旦提交，批次已足额担保并可能已发出兑换券，**不能回滚发行、退还托管或退还手续费**；后续发券或恢复问题只能推进剩余 `PENDING` 块、按 5.7 冻结未知块，不能改走“发行失败补偿”。`ACTIVATE_BATCH` 与 `DELIVER_VOUCHERS` 分块均各自写前落盘，因此“批次已生效但券只发了一部分”的状态可恢复：已 `DONE` 的块记录为已交付，只有结果不明的当前块需要管理员确认已交付或授权一次补发，后续 `PENDING` 块继续按原计划发放。

### 5.3 兑换（REDEEM）

1. **请求校验与快照**：主线程收到一次持券使用，确认来自期望的手、不是重复事件；记录 `redemption_id`（全流程唯一幂等键）、批次、兑换者 UUID 等，持久化 `CREATED` 交易。每个玩家同时只处理一笔交互，监听器必须保证一次物理交互不产生两个独立兑换请求。
2. **RESERVE_QUOTA**：SQLite 事务内执行 4.2 的条件更新并插入 `redemption_claims(OPEN)`；影响行数不是 1 就拒绝（不产生任何外部副作用）。业务里程碑为 `RESERVED`。
3. **CONSUME_VOUCHER**：先把该步骤标 `STARTED`；主线程核对手中兑换券仍在，消耗恰好一张（从对应堆叠减一或清空该手物品），标 `DONE`；里程碑 `VOUCHER_CONSUMED`。若在尝试消耗之前就确认失败（如券已不在），可在纯 SQLite 事务里退回预留名额并关闭 claim，交易 `FAILED`；一旦消耗步骤已 `STARTED`，结果不明就冻结。
4. **REWARD_PENDING 与逐项交付**：在首个交付动作之前推进到 `REWARD_PENDING` 业务里程碑（由步骤日志投影，不写入 `voucher_transactions.state` 的另一套枚举）。奖励包的每个奖励项各是一个步骤：
   - `DELIVER_ITEM:<line_no>`：主线程把该物品堆放入兑换玩家背包，放不下的在玩家位置生成普通掉落，掉落实体生成即确认这一项已交付。
   - `DEPOSIT_CURRENCY:<line_no>`：Vault 存入该金额，只有 Vault 明确确认入账才算这一项已交付。
   每一步都先落 `STARTED`。成功项永久记 `DONE`，不会因后面的项失败而重发或回退；结果不明项冻结整笔为 `RECOVERY_REQUIRED`。
5. **收尾**：全部奖励项 `DONE` 后，在同一个 SQLite 事务中把 claim 标为已交付、扣减对应 `escrow_items`/`escrow_currency`、把交易标 `COMPLETED`。某步产生确定失败但此前已有交付或无法安全补偿时，保持未完成并进入恢复流程，不能伪造完成。

每条 REDEEM 只能拥有一个 claim；`redemption_id` 主键和 claim 唯一约束是重复兑换的最后防线。即使监听事件、重试或玩家复制物品，扣减也只能影响一次数据库额度。

### 5.4 到期（EXPIRE）

- 到期检查发生在每次兑换的 SQL 条件中；即使后台任务延迟，过期后也无法再兑。另外，插件启动、周期任务和领取前都会推进已到期批次的状态。
- 对每个 `ACTIVE` 且 `expires_at <= now` 的批次，在 SQLite 事务中把状态改为 `EXPIRED`，并固定该时刻的 `remaining_quantity`。只对仍未兑换的部分创建 `expiry_refund_claims`，记录应返还的物品单位/货币，归发行人所有，无领取期限。
- 到期事务不改变 `remaining_quantity` 或 `redeemed_quantity`。之后由返还交付确认来减少 `escrow_*` 和结清 refund claim，不能因为到期直接把 escrow 清零。
- 若仍有此前占用名额的 redeemer claim 未完成，它继续按原 `redemption_id` 完成交付；到期退款只覆盖 `remaining_quantity` 对应的部分，二者不得串用。
- 对返还中的货币，到期流程可尝试一次存款到发行人 Vault 余额（同样写前日志）；明确失败则留在待领取返还，结果不明则 `RECOVERY_REQUIRED`。物品不自动掉落给离线的发行人，只通过领取发放。
- 如果没有未兑换余额，到期只需把状态置为 `EXPIRED`，不产生空或零额 refund claim。

### 5.5 领取（CLAIM）

- 玩家执行 `/myvoucher claim` 时，只选择**自己作为发行人**的、仍为待领取的到期返还；可以一次处理多条，但每条 claim 都有自己的受审计交付记录。
- 每个尚未交付的奖励项/货币项都是独立外部步骤：物品入发行人背包，放不下的按普通掉落生成在发行人位置；货币经 Vault 存入发行人余额并确认。
- 确认交付后在同一 SQLite 事务中扣减对应 escrow、标记该项及 claim 已结清。只完成一部分时，其他项继续保留；若结果不明则进入 `RECOVERY_REQUIRED`，不自动重发。已结清的 claim 不可再次领取。

### 5.6 转让（TRANSFER）

- `/myvoucher transfer` 是 FREE 批次的在线交付便捷命令，不是所有权登记，也不进入兑换额度账。它只检查发送者确实持有的该批有效券数量，接收者在线，并在主线程把指定数量匹配物品移入接收者背包；放不下的按普通掉落落在接收者位置。
- 成功后可尽力向独立表 `voucher_transfer_logs` 追加一条转让日志（发送者、接收者、批次、数量、时间）。它是非权威的审计辅助，不放进 `voucher_transactions` 操作状态机；日志写入失败不回滚已经完成的物品交付，也不影响任何人的兑换权。查询到的转让历史必须声明该日志可能因写入失败而缺失。
- BOUND 券不通过该命令转让；其普通物理移动仍可能存在，但不改变绑定兑换人。

### 5.7 人工恢复（RECOVERY）

- `RECOVERY_REQUIRED` 的交易不是失败交易：它有些步骤已知完成，有些结果未知。管理员视图必须展示原操作类型、批次、相关玩家、每个步骤状态/时间/证据（Vault 返回摘要、物品项序号、是否生成掉落等）和可用动作。
- **确认已交付/已生效**：管理员以高权限命令明确确认那个未知步骤已发生，填写原因；系统把该步骤的裁决记录写入审计，继续按原步骤序列收尾或结案。不能静默把未知当成功。
- **授权补发/重试一次**：只允许针对那个未知步骤，沿用原 `txn_id`/claim。`voucher_transactions.manual_retry_used` 置为 1（每个交易最多一次）；重试本身还是先落 `STARTED`。成功则正常收尾；再次结果不明时保持 `RECOVERY_REQUIRED`，不能再次授权。
- 管理员对非奖励类外部步骤（手续费、Vault 扣款/退款等）也按同样原则裁决：“确认已生效”或“授权重试一次”，不可跨步骤任意重跑。
- 所有裁决写入 `audit_events`：管理员 UUID、时间、交易 ID、步骤、选择、原因、结果。任何代码路径都不能把 `RECOVERY_REQUIRED` 自动改回可重试。

## 6. Vault 经济、财库与金额边界

### 6.1 启动与可用性

- `plugin.yml` 中 Vault 是 `depend`，Oraxen/Nexo 是 `softdepend`。VaultAPI 只是 `compileOnly` 依赖；Vault 插件和经济提供者由服务器运行环境提供，绝不进入 myVoucher 的 JAR，也不能被 shading/relocation 打包进产物。
- 经济适配层只引用 `net.milkbowl.vault.economy.Economy` 等 Vault 公开 API，不引用 EssentialsX、XConomy 等具体经济插件的类。开发和验收先使用 EssentialsX Economy 作为 Vault 提供者；其他提供者在 EssentialsX 验证通过后再单独兼容性验证。
- 插件启动时确认 Vault 插件已启用，并通过 Bukkit `ServicesManager` 取得 `Economy` 服务的 `RegisteredServiceProvider`；Provider 必须存在且 `isEnabled()` 为真。若其他插件在启动阶段稍后才注册/启用 Economy，允许在当前启动流程内延迟到所有插件启用后的首次安全检查再确认；在 Provider 可用前不注册任何会动用经济的玩家功能。最终仍不可用就记录明确原因并禁用整个 myVoucher，不提供“无 Vault 运行模式”。
- 运行中经济提供者失效时，任何依赖 Vault 的步骤在动账前失败；手续费不会被跳过。恢复待裁决交易在 Vault 恢复前可以查看，但不能靠猜测重放。

### 6.2 精度与转换

- 适配器只通过 Vault `Economy` 公开接口操作：读取 `isEnabled()`、`fractionalDigits()`、查询余额、`withdrawPlayer`、`depositPlayer`；手续费财库还使用 `hasBankSupport()`、`getBanks()`、`bankBalance()`、`bankDeposit()` 等公开能力（具体方法以编译依赖的 VaultAPI 为准）。不反射调用某个经济插件的私有账户实现。
- `scale = 管理员覆盖 ? 配置值 : (fractionalDigits() >= 0 ? fractionalDigits() : 2)`。默认配置为 2；把最终 scale 存入批次，账本用 minor units。
- 所有领域金额与配置都从十进制文本构造 `BigDecimal`/`Money`；禁止 `new BigDecimal(double)` 这类把二进制浮点误差带进来的做法。发往 Vault 时按快照 scale 转成 `double`；`EconomyResponse` 的 `amount`、`balance`、`transactionSuccess()` 与错误信息记录为证据。若返回金额与请求不一致或响应不明确，不得当成成功入账。
- Vault 调用没有幂等键，也不是事务资源；适配器只是包装和记录响应。是否重试由步骤日志决定，不因“再调一次应该没关系”而重试。

### 6.3 货币托管

- 不需要插件专属 Vault 银行账户。发行时从发行人余额扣除货币托管总额，在 `escrow_currency` 记为对持券人的负债；交付/返还是对相应玩家真实 Vault `depositPlayer`。
- 只有响应确认入账才减少 escrow。账本和实际经济余额不一致、或 Vault 结果不明确时，停止自动流程并进入恢复，不靠再存一次“补齐”。
- 货币托管永远不得挪作手续费或别批用途；手续费到账与 escrow 负债各自独立证据。

### 6.4 财库（手续费收款）

- 配置支持两种真实财库：Vault 银行账户（要求 `hasBankSupport()`）、或管理员指定的财库玩家 UUID（走普通 `depositPlayer`）。两者都不可用时手续费不能启用；管理员开启收费前必须先验证财库真实可用。
- 财库收款通过接口（包结构中的 `TreasuryProvider`）抽象可用性检查、从发行人扣款、向财库入账与冲正，不能假设所有 Vault 经济插件都支持银行账户。草案中的 `boolean deposit(UUID issuer, BigDecimal amount)` 简化签名已被取代：发行人付款人与财库收款人是不同账户，且一次调用无法表达“明确成功/明确失败/结果不明”和 Vault 证据。阶段 3 定稿的接口应返回结构化结果（阶段结果 + 金额/账户/响应证据），或提供能区分同样状态的操作方法，而不是只返回 boolean。
- 收费由两个外部步骤组成：从发行人处扣款；向财库入账。`treasury_transactions` 记录每步请求/响应；只有两步均确认，才把该笔标为 `CONFIRMED`。如果扣款成功而入账失败或不明，转入补偿/恢复，绝不记为已收，也不把发行当成功。
- 手续费默认关闭（`enabled: false`），示例金额每张 `10.00`；管理员可用命令修改并持久化。启用手续费但财库不可用时，发行被拒绝；不能自动当作免费发行。

## 7. 物品、兑换券与 PDC

### 7.1 兑换券物品

- 兑换券的材质/显示模板由配置决定；批次的 PDC 至少包含 myVoucher 命名空间下的 `batch_id`（以及可选的格式版本键）。同一批次签发的每个兑换券使用完全相同的数据，保证同批可堆叠；不同批次因为 `batch_id` 不同而不可堆叠。
- 券面按奖励包摘要、模式、绑定兑换人（BOUND）、到期时间（若设置，必须显著可见）和简短批次标识展示。展示文字不是权威；修改名称/Lore 不会创造额度。
- 不在每次兑换后改写券面或 PDC 中的“剩余数量”。剩余与已兑换只在数据库；因此不需要为了展示同步而破坏堆叠一致性。
- 验证器至少检查：物品非空、有可解析的 `batch_id`、批次存在且为 ACTIVE、未到期、未兑换数 > 0、BOUND 时使用者为绑定兑换人。未知/损坏的 PDC、非本插件的兑换券或伪造 Lore 一律拒绝。
- 使用真实 Paper API 的 `PersistentDataContainer`；不要用显示名或 Lore 解析作为身份依据。一次右键只兑换一张，掉落/交易等普通物品流转不触发消费。

### 7.2 物品序列化与可往返校验

- 物品快照使用目标 Paper 版本提供的完整 ItemStack 序列化机制（阶段 5 前先对照实际依赖 API 确认具体方法和版本行为），保存为字节并带格式版本。禁止手写 NBT/String 拼接。
- 收托管前对每个物品项做 serialize → deserialize → 与原物品比较（材质、数量、完整 ItemMeta/数据组件等价）；不等价就在任何扣款前拒绝发行。`ItemStack` 的简单显示比较不足以证明可还原。
- 需要保留附魔、耐久、名称、Lore、PDC、属性、容器内容等全部数据；"可往返"由实际校验证明，不靠类型白名单。
- 恢复时使用保存的完整快照。反序列化失败、或自定义物品在还原后不再被对应 provider 识别为同一物品时，进入人工核查，绝不静默替换成普通物品或近似物品。
- 自定义物品适配器只在对应插件已加载时启用；保存 provider 名、物品 ID、材质等辅助信息，但始终保留完整序列化数据作为恢复依据。

### 7.3 自定义物品适配接口（阶段 5）

阶段 5 在 `integration/oraxen`、`integration/nexo` 中以统一接口隔离具体插件 API，计划形态如下；最终方法签名在实现前按目标服务器实际安装的 Oraxen/Nexo 版本核验，不把本段视为已实现 API：

```java
public interface CustomItemProvider {
    String providerName();
    boolean isAvailable();
    boolean isCustomItem(ItemStack item);
    String getItemId(ItemStack item);
    ItemStack createItem(String itemId, int amount);
}
```

实现划分为 `VanillaItemProvider`、`OraxenItemProvider`、`NexoItemProvider`。托管和恢复不能只保存自定义物品 ID，必须同时保存完整 ItemStack 序列化快照，并可在辅助元数据中记录 Provider 名称、自定义物品 ID、原始 Material 和序列化数据版本，以保留附魔、Lore、属性、耐久、PDC 等数据。

## 8. 多语言与本地化

### 8.1 消息目录与组件

- 初版内置 `zh_CN`、`en_US` 两套完整目录，资源位于 `src/main/resources/lang/zh_CN.yml`、`src/main/resources/lang/en_US.yml`（UTF-8）。配置项 `language.default-locale` 默认 `zh_CN`，`language.use-client-locale` 默认 `true`。
- `i18n` 包提供 `MessageKey`（稳定键）、`MessageCatalog`（某语言标签的只读消息表）、`MessageService`（按语言标签、键、命名参数渲染）和 `LocaleResolver`（为发送者解析语言）。Paper 的发送者/玩家类型只在表现层适配；业务层只返回稳定错误码与参数，或接收语言标签和键。
- `MessageService` 输出 Adventure `Component` 或纯文本，由命令、监听器或物品展示层发送。消息值支持 Adventure/MiniMessage 格式；插值参数（玩家名、物品名等用户或数据内容）按字面转义，不当作格式标签解析。
- 初版只加载内置目录；外部语言包热加载不在范围内。新增语言时只需增加同键资源、登记语言标签并补充测试，不改 service、listener、repository 或账务逻辑。

### 8.2 解析顺序与校验

- 语言标签使用规范化的大小写与下划线形式登记：`zh_CN`、`en_US`。Bukkit 的 `Player.locale()` 返回值先规范化，再匹配受支持标签。
- 玩家是发送者且 `use-client-locale` 开启时：受支持的客户端语言优先，否则使用 `default-locale`。控制台、离线上下文或没有语言的发送者使用 `default-locale`。`default-locale` 未配置或不受支持时记录警告并回退到内置 `zh_CN`。
- 缺键的回退顺序是：请求语言 → 服务器默认语言 → 内置 `zh_CN` → 键名本身；记录一次可诊断的警告。模板缺少必需占位符或目录加载失败属于启动/测试失败项。
- 启动时与测试中校验两份目录键集合相同、每个键的值非空、同一键的命名占位符集合相同。缺键回退只用于语言包损坏时的容错，内置目录不得依赖回退。

### 8.3 本地化与权威边界

- **不翻译的稳定标识**：`/myvoucher` 命令与子命令字面量、参数名、权限节点、配置键、PDC 键、数据库表/列/状态值、错误码、审计动作码、语言标签。帮助文本、提示、成功/失败反馈、错误说明和管理员可读输出可以翻译。
- 数据库、交易日志、`audit_events` 与日志保存稳定状态、错误码和结构化参数，不把某种语言的整句当作状态依据。管理员填写的自由文本原因保留原文并进入审计。
- 业务语义在持久化完成后再由表现层渲染文案；翻译查找与格式化不进入资产事务的关键路径，文案异常不会回滚或重复已经确定的结果。
- 配置金额使用固定十进制点号、`BigDecimal` 与 minor units，解析与存储不随语言改变；只在显示时按 locale 格式化数字或金额，显示值不能用于回写或判定。
- 兑换券名称与 Lore 在发行发券时用服务器当时的 `default-locale` 渲染进物品快照并固化；同批完全相同，不随查看者、客户端语言或之后配置变化重渲染。命令帮助、查询反馈等即时文本按查看者语言渲染。券面语言不影响 PDC 识别与数据库判定。

### 8.4 测试要求

- `i18n` 单元测试覆盖两份目录的键集合一致、命名占位符一致、非空值、语言标签规范化、玩家语言选择、控制台回退、缺键回退与警告、参数按字面转义。
- MockBukkit 与真实服务器测试至少覆盖 `zh_CN`、`en_US` 和一种不支持的语言（如 `fr_FR`）下的帮助与错误消息；验证修改 `default-locale` 后旧券显示不变、同批仍可堆叠。

## 9. 线程、并发与生命周期

### 9.1 线程边界

- **主线程**：命令入口与事件监听器、读取/扣除/发放物品、修改背包、生成掉落、读取玩家在线状态；任何 Bukkit/Paper 世界对象不能泄漏到其他线程。
- **数据库执行器**：阻塞 JDBC 操作、事务和启动扫描在专用执行器上执行，通过主线程调度器把需要游戏状态的动作跳回主线程；主线程从不执行阻塞 SQL。
- **Vault 适配器**：Vault API 不保证线程安全。所有 Vault 调用经 `economy` 适配器串行化；默认在服务器主线程调用，除非对目标经济提供者明确验证了异步安全。无论调用线程如何，意图日志都必须在调用前落盘。
- **操作协调器**：同一玩家的兑换、发行、领取、转让等操作必须单飞；同一批次的额度扣减和到期由数据库条件更新/唯一约束做最终串行化。等待数据库/Vault 期间用每玩家/每批次的内存门闩阻止重叠操作，并在主线程动作前再次核对快照，门闩只是性能与用户体验优化，不是正确性的唯一保证。
- 事件去重：Paper 的交互事件可能因主/副手或同一 tick 多次触发；监听器必须只对预期的那一次交互生成一个兑换请求，不能依靠“扣了两次就扣两次”。
- 关闭：先停止接收新请求，尝试在超时内完成/持久化当前步骤，关闭执行器、连接池和存储；未完成交易保持非终态，下次启动按第 5 节恢复。不得在关闭时强行标记完成。

### 9.2 并发与竞争

- 两个玩家同时兑换最后一张：两者都尝试同一条件更新，只有一个影响行数为 1，另一个终止且没有外部副作用。
- 到期任务与兑换竞争：到期状态更新和扣减都带 `expires_at` 条件，SQLite 写事务保证串行。
- 重复点击/网络重试/监听重复：同一玩家的操作门闩 + `redemption_id` 唯一键 + 步骤日志；不同 `redemption_id` 的多次有效兑换如果玩家确实有多张券，是各自的独立兑换。
- 所有数据库写入都由短事务组成，事务内不做外部调用；不依赖进程内的内存锁表作为持久状态。

## 10. 查询、审计与备份

- `/myvoucher list` 在 FREE 无记名模型下不能列出“我持有的券”；它展示“我发行的批次 + 我的兑换/领取记录”，其余信息来自实际物品和批次查询。
- `/myvoucher history` 与管理员历史来自 `voucher_transactions`、claim、`audit_events` 与 `voucher_transfer_logs` 中尽力而为的转让日志；必须标明 FREE 转让日志可能缺失、不完整。敏感操作日志记录 UUID/交易号/批次号，不把完整序列化物品或无用隐私写进普通日志。
- 备份使用 SQLite 一致性备份方式生成单文件快照并做 `PRAGMA integrity_check`，不要直接复制正在写的裸文件或漏掉 WAL。备份本身记录操作者与结果；恢复流程需要停服并验证 schema 版本。备份路径/保留策略可配置，管理员命令应返回实际结果。
- 数据库迁移、备份与恢复测试是阶段 6 的硬门槛，见 PRD 第 15 节。

## 11. 测试策略与故障注入

| 层 | 重点与工具 |
| --- | --- |
| 领域单元测试 | 批次不变量、奖励包金额/数量、金额精度与拒绝规则、claim 唯一性、步骤状态转换，禁止依赖 Bukkit 服务器 |
| SQLite 集成测试 | 临时数据库文件上执行迁移、唯一约束、条件扣减、并发最后一张、事务回滚、escrow 归因、备份/恢复 |
| MockBukkit 流程测试 | 命令、监听器、背包扣除、兑换/发行/领取的主流程，用假 Vault/Economy 和可控时钟；验证失败路径不发第二份 |
| 真实 Paper 集成测试 | PDC、完整 ItemStack 往返、同批堆叠/拆分、普通掉落生成与消失边界、Vault 真实 API 交互、Oraxen/Nexo 适配（已安装时） |
| 故障注入 | 每个关键步骤在 `STARTED` 后、结果保存前杀进程：手续费存入财库后、发行扣物品后、扣货币后、占名额后、扣券后、物品入包后、掉落生成后、激活批次后分块发券中途、Vault 入账后、到期生成返还中、领取交付中；重启后必须是可解释的已完成、按规则补偿/恢复待裁决，不能自动多发 |

最低安全测试集必须包含：复制/伪造兑换券不增额度、并发兑换不超额、旧券/过期券拒绝、无效 PDC 拒绝、重启恢复、数据库失败回滚、奖励结果不明不自动重发、管理员裁决一次上限、手续费不到账不得发行成功、无 Vault 不启用插件。

MockBukkit 不能替代真实服务器对 Paper 序列化、PDC 和实体行为的验证。不得为了让测试通过而关闭安全检查或把失败改成成功。

Vault 兼容性验收基线与测试经济服务：Paper 26.4.1 + Vault 1.7.3 + EssentialsX 2.22.0（含 EssentialsX Economy）。T002 只验证配置、Vault/Provider 检测和经济接口初始化，不实现扣款、存款或托管业务；阶段 3 再依据故障恢复设计实现真正的经济操作。

T001 时的依赖现实：已发布的最新 MockBukkit 是 `mockbukkit-v26.3:4.134.1`，内置校验要求其测试运行时使用 Paper API `26.3.build.272-stable`。在 MockBukkit 发布匹配 Paper API 26.4.1 的构建之前，主代码用 Paper API `26.4.1.build.81-alpha` 编译，而 MockBukkit 单元测试的编译/运行 classpath 固定到它匹配的 `26.3.build.272-stable`；这只能验证在两者间兼容的 API，任何 26.4.1 专有行为必须由真实 Paper 服务器集成测试覆盖。MockBukkit 发布对应版本后，将测试依赖与版本提升到 26.4.1 并删除该临时分歧。

## 12. 实施约束与未在本文锁定的细节

- 阶段顺序与退出门槛以 PRD 第 15 节为准；没有明确任务分配不得提前实现后续阶段功能。
- 命令的精确语法、配置文件中数值上限/超时等默认值、内部类名与表字段的具体 SQL 类型，可在对应阶段实现前细化；细化不得改变 PRD 的规则、ADR 的决策或本文的持久化/恢复边界。
- 发现文档之间或代码与文档之间的冲突时，先向用户指出并更新权威文档，不在代码里“先按方便的实现”。
