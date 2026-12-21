# **myVoucher：从最小实现开始的 AI 代理开发方案**

> **已归档的草案。** 本文记录拷问前的原始方案；其中关于取消、管理员撤销、手续费默认值、Vault 可选性等规则已被 [docs/PRD.md](docs/PRD.md)、[docs/ARCHITECTURE.md](docs/ARCHITECTURE.md)、[GLOSSARY.md](GLOSSARY.md) 与 [docs/adr](docs/adr) 中的确认结论取代。实施以确认文档为准。

我建议将 myVoucher 设计成一个**分阶段交付、每阶段都能编译、启动和测试的独立 Paper 插件项目**。

开发原则是：不要让 AI 代理一次性生成整个插件，而是让它按照明确的任务、接口、验收标准和安全约束逐步实现。每个阶段完成后，必须通过构建和测试，才能进入下一阶段。

这份方案以目前已经确定的规则为基础，尤其是：

- Paper 26.4.1。
- Java + Gradle Kotlin DSL。
- Vault 经济系统。
- SQLite 首发，预留 MySQL/MariaDB。
- Oraxen、Nexo 作为可选自定义物品适配器。
- 玩家可以发行多张可堆叠兑换券。
- 一批兑换券有一个批次 UUID，每次兑换消耗一张。
- 支持自由转让和指定玩家绑定。
- 发行时托管资产，取消时退还未兑换部分。
- 每张票据收取固定手续费，默认示例为 10G。
- 防复制、防重复兑换、交易日志、异常恢复。

**最重要的架构决定：数据库才是票据资产和兑换额度的唯一权威来源，玩家背包中的票据物品只是兑换凭证。** 任何物品复制、拆分、合并操作，都不能增加数据库中的兑换额度。

## **1. 先固定技术基线**

根据 PaperMC 当前开发文档，Paper 26.1 及以上版本要求 Java 25，因此本项目应以 **JDK 25** 为开发和构建基线，而不是此前暂时考虑的 Java 21。Paper 官方仓库也给出了 26.4.1 对应的 API 依赖形式。

[image](https://www.google.com/s2/favicons?domain=https://docs.papermc.io\&sz=32)

PaperMC Docs+2



| 项目      | 决定                                   |
| ------- | ------------------------------------ |
| 插件名称    | `myVoucher`                          |
| 插件主语言   | Java                                 |
| JDK     | 25                                   |
| 构建系统    | Gradle Kotlin DSL                    |
| 服务端 API | Paper API 26.4.1                     |
| 数据库     | SQLite                               |
| 数据访问    | JDBC，建议使用 HikariCP                   |
| 经济接口    | Vault API                            |
| 票据标识    | Bukkit PersistentDataContainer       |
| 测试      | JUnit 5 + MockBukkit；关键流程另做真实服务器集成测试 |
| 版本控制    | Git                                  |
| 构建产物    | `myVoucher-x.y.z.jar`                |

建议第一版采用传统 Bukkit 插件入口 `plugin.yml`，不要为了使用新特性而同时引入实验性的 Paper 插件加载机制。Paper 官方文档明确区分了传统插件和仍处于实验阶段的新插件格式。

[image](https://www.google.com/s2/favicons?domain=https://docs.papermc.io\&sz=32)

PaperMC Docs+1



**关于自定义物品：** Oraxen 官方提供公开 API，并建议在非强依赖场景中采用 `softdepend`；因此可以把它放在独立适配模块中。

[image](https://www.google.com/s2/favicons?domain=https://docs.oraxen.com\&sz=32)

Oraxen Documentation

&#x20;Nexo 也采用同样的模块隔离原则，但具体 API 版本和调用方式必须在开发该阶段时根据目标服务器实际安装版本核验，不能让 AI 猜测 API。



## **2. 项目最终结构**

建议使用单一 Gradle 项目，按包划分模块，而不是一开始就建立复杂的多模块 Gradle 工程。这样 AI 代理更容易理解依赖关系，也方便后期重构。

```
myVoucher/
├── .github/
│   └── workflows/
│       └── build.yml
├── docs/
│   ├── PRD.md
│   ├── ARCHITECTURE.md
│   ├── DATABASE.md
│   ├── SECURITY.md
│   ├── RECOVERY.md
│   ├── TEST_PLAN.md
│   └── CHANGELOG.md
├── gradle/
├── src/
│   ├── main/
│   │   ├── java/
│   │   │   └── your/package/myvoucher/
│   │   │       ├── MyVoucherPlugin.java
│   │   │       ├── bootstrap/
│   │   │       ├── command/
│   │   │       ├── config/
│   │   │       ├── domain/
│   │   │       │   ├── VoucherBatch.java
│   │   │       │   ├── VoucherStatus.java
│   │   │       │   ├── VoucherMode.java
│   │   │       │   └── RewardDefinition.java
│   │   │       ├── repository/
│   │   │       │   ├── VoucherRepository.java
│   │   │       │   └── TransactionRepository.java
│   │   │       ├── database/
│   │   │       │   ├── DatabaseManager.java
│   │   │       │   └── migration/
│   │   │       ├── economy/
│   │   │       │   └── VaultEconomyProvider.java
│   │   │       ├── item/
│   │   │       │   ├── VoucherItemFactory.java
│   │   │       │   ├── VoucherItemValidator.java
│   │   │       │   └── ItemSerializer.java
│   │   │       ├── escrow/
│   │   │       ├── service/
│   │   │       │   ├── IssueService.java
│   │   │       │   ├── RedeemService.java
│   │   │       │   ├── TransferService.java
│   │   │       │   └── CancelService.java
│   │   │       ├── recovery/
│   │       ├── listener/
│   │       ├── integration/
│   │       │   ├── oraxen/
│   │       │   └── nexo/
│   │       └── util/
│   │   └── resources/
│   │       ├── plugin.yml
│   │       ├── config.yml
│   │       └── messages.yml
│   └── test/
│       └── java/
│           └── your/package/myvoucher/
├── build.gradle.kts
├── settings.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
├── .gitignore
└── README.md
```

`your/package` 只是占位符。正式开发时，选定一个稳定的 Java 包名后不要随意修改。

## **3. 必须先确定的业务数据模型**

AI 代理开始写代码之前，必须先建立统一的数据模型，避免不同阶段各自创造一套票据结构。

### **3.1 票据批次**

一批票据使用一个 `batch_id`，同批次的票据可以堆叠。

| 字段                   | 说明                       |
| -------------------- | ------------------------ |
| `batch_id`           | UUID，整批唯一标识              |
| `issuer_uuid`        | 发行者 UUID                 |
| `mode`               | FREE 或 BOUND             |
| `bound_uuid`         | 指定兑换者 UUID，可为空           |
| `total_quantity`     | 发行总数                     |
| `remaining_quantity` | 剩余可兑换数                   |
| `redeemed_quantity`  | 已兑换数                     |
| `status`             | ACTIVE、CANCELLED、EXPIRED |
| `created_at`         | 发行时间                     |
| `expires_at`         | 可选到期时间                   |

### **3.2 每张票据的奖励定义**

这里需要区分**每张票据奖励**和**整批托管资产**。

例如，发行 64 张下界合金锭兑换券：

```
批次：BATCH-001
发行数量：64

每张票据奖励：
  下界合金锭 × 1

整批托管：
  下界合金锭 × 64
```

如果每张票据奖励 100G，那么 64 张票据需要托管 6400G。

数据库应保存每张票据的奖励定义，并根据发行数量计算托管总量。不能只保存一个含义模糊的总奖励数量。

### **3.3 必须保持的业务不变量**

以下规则应写进 `ARCHITECTURE.md`，所有服务和数据库操作都必须遵守。

1. `total_quantity = remaining_quantity + redeemed_quantity`，取消和过期时也不能破坏数量账目。
2. `remaining_quantity` 永远不能小于零。
3. 一批票据最多只能成功兑换 `total_quantity` 次。
4. 每次成功兑换只能消费一张票据，并创建一份奖励发放记录。
5. 拆分、合并、转让不改变批次的剩余兑换额度。
6. 取消后，所有尚未兑换的票据立即失效。
7. 复制票据不能产生新的批次或兑换额度。
8. 已完成的交易不能通过重试再次扣款或发奖。
9. 发行手续费和票据托管资产必须分开记账。
10. 数据库中的状态优先于物品 PDC 中的信息。

**额外限制：** 同一批次的票据必须具有完全一致的 PDC 和 ItemMeta，才能堆叠。不同批次的票据不能堆叠。每个实体 ItemStack 的实际数量受 Minecraft 物品最大堆叠数限制。

## **4. 数据库设计**

第一版使用 SQLite。建议采用数据库迁移机制，不要每次启动都直接重建表。

建议的表结构：

| 表名                      | 作用               |
| ----------------------- | ---------------- |
| `schema_version`        | 数据库迁移版本          |
| `voucher_batches`       | 批次和剩余兑换额度        |
| `voucher_rewards`       | 每张票据的奖励定义        |
| `voucher_transactions`  | 发行、兑换、转让、取消等交易记录 |
| `redemption_claims`     | 每次兑换的奖励发放记录      |
| `escrow_items`          | 托管物品数据           |
| `escrow_currency`       | 托管货币账目           |
| `treasury_transactions` | 发行手续费账目          |
| `plugin_settings`       | 数据库内需要持久化的设置     |

数据库设计要求：

- 所有 UUID 使用统一格式存储。
- 金额使用 `DECIMAL` 或以最小货币单位存储的整数，避免使用 `float` 或 `double` 作为账本金额。
- 所有重要操作使用数据库事务。
- 对 `batch_id`、交易 ID、领取 ID 建立唯一约束。
- 对兑换额度进行带条件的原子更新。
- 任何事务都必须有明确状态，不能只依赖日志文本。
- SQLite 启用合理的 busy timeout 和 WAL 模式，并明确备份策略。

例如兑换额度扣减不能采用“先读取剩余数量，再减一”的无保护方式。应使用类似下面的条件更新：

```
UPDATE voucher_batches
SET remaining_quantity = remaining_quantity - 1,
    redeemed_quantity = redeemed_quantity + 1
WHERE batch_id = ?
  AND status = 'ACTIVE'
  AND remaining_quantity > 0;
```

必须检查影响行数是否为 1。否则就拒绝本次兑换。

## **5. 最重要的安全设计：兑换、发奖与恢复**

这是整个项目最容易被 AI 写错的地方。

数据库、Vault、玩家背包和 Minecraft 世界不是一个共同事务系统。不能承诺它们天然具有真正的跨系统原子性。

建议采用**持久化操作日志 + 状态机 + 幂等操作 + 故障恢复**。

兑换记录至少有以下状态：

```
CREATED
   ↓
RESERVED
   ↓
VOUCHER_CONSUMED
   ↓
REWARD_PENDING
   ↓
COMPLETED
```

异常时：

```
FAILED
RECOVERY_REQUIRED
```

每次兑换必须创建独立的 `redemption_id`，作为幂等键。

核心规则：

- 一个 `redemption_id` 只能对应一次额度扣减。
- 一个 `redemption_id` 只能对应一份奖励。
- 重试必须恢复原交易，而不是重新创建交易。
- 插件启动时扫描未完成交易。
- 不确定是否已发放的奖励必须进入人工核查或安全隔离状态，不能盲目自动发放第二次。

特别要注意：数据库写入与玩家背包保存之间不存在原子提交。即使采用恢复队列，也必须明确处理“奖励已经进入背包，但领取状态还未保存”等崩溃窗口。第一版应宁可将可疑交易冻结并要求管理员核查，也不能在无法证明奖励尚未发放时自动重发。

同样，发行时从玩家背包扣除物品与数据库写入也有崩溃窗口。需要在扣除前创建持久化发行事务，保存完整物品快照，使用恢复状态机处理不确定结果。

**这不是可以靠多写几个&#x20;**`try/catch`**&#x20;解决的问题，而是必须在设计阶段处理的账本一致性问题。**

## **6. 分阶段开发计划**

以下每个阶段都可以直接拆成 AI 代理任务。建议一个阶段一个 Git 分支，验收通过再合并。

### **阶段 0：建立项目规范和开发环境**

第一阶段目标：让代理能可靠地开始工作

**代理任务**

1. 创建 Gradle Kotlin DSL 项目。
2. 配置 JDK 25 Toolchain。
3. 添加 Paper API 26.4.1。
4. 添加 SQLite JDBC、Vault API 和测试依赖。
5. 建立项目目录结构。
6. 创建 `plugin.yml`、`config.yml`、`messages.yml`。
7. 创建 `MyVoucherPlugin` 主类。
8. 创建 GitHub Actions 构建工作流。
9. 编写 README，说明构建、安装和测试方式。

**本阶段不实现任何票据业务。**

验收标准：

- `./gradlew clean build` 成功。
- 生成 JAR。
- JAR 能在 Paper 26.4.1 上加载。
- `/myvoucher` 命令能够执行。
- 插件关闭时正确释放资源。
- GitHub Actions 能自动构建。

建议先让 AI 代理完成这一阶段，不要急于加入 Vault 或 SQLite 业务。

### **阶段 1：数据库与基础领域模型**

**代理任务**

1. 实现 `DatabaseManager`。
2. 实现 SQLite 连接管理。
3. 实现数据库迁移机制。
4. 创建上述数据库表。
5. 实现 `VoucherBatch`、`RewardDefinition` 等领域对象。
6. 实现 Repository 接口。
7. 实现基本查询、插入、更新、事务操作。
8. 编写数据库单元测试。

**暂时不接触玩家背包，不扣除任何物品和货币。**

验收标准：

- 插件启动时自动创建数据库。
- 数据库升级不会丢失已有数据。
- 重启服务器后批次数据仍然存在。
- 相同 UUID 不能重复创建批次。
- 剩余数量不能被更新为负数。
- 并发执行兑换额度扣减时，不会超额成功。
- 数据库关闭后不会遗留连接。

### **阶段 2：最小可用票据系统（MVP）**

第一个真正可玩的版本

这一阶段先不做 Vault、Oraxen、Nexo、GUI 和转让。

**仅实现原版物品票据。**

建议 MVP 限定：

- 只能发行一种原版物品。
- 每张票据兑换一种固定物品。
- 支持一次发行多张。
- 支持堆叠、拆分。
- 每次右键只兑换一张。
- 先实现 FREE 模式。
- 只允许发行者取消整批未兑换票据。
- 暂时不收手续费。

代理任务：

1. 实现 `VoucherItemFactory`。
2. 实现 PDC 批次标识。
3. 实现票据物品验证。
4. 实现发行命令。
5. 实现右键兑换监听器。
6. 实现票据数量扣减。
7. 实现奖励发放记录。
8. 实现批次取消。
9. 实现玩家查询自己的票据。
10. 编写发行、兑换、取消测试。

推荐最小命令：

```
/myvoucher create <物品ID> <每张奖励数量> <票据数量>
/myvoucher list
/myvoucher cancel <批次ID>
```

例如：

```
/myvoucher create NETHERITE_INGOT 1 64
```

含义是发行 64 张票据，每张兑换一个下界合金锭。

注意：命令参数只是 MVP 的简化接口，后续可以改成更友好的交互方式。

**本阶段最重要的验收用例：**

| 测试         | 预期结果        |
| ---------- | ----------- |
| 发行 64 张    | 背包获得 64 张票据 |
| 拆成 32 + 32 | 两组仍然有效      |
| 合并同批次票据    | 正常堆叠        |
| 复制票据物品     | 不增加可兑换总量    |
| 兑换一张       | 只发放一个奖励     |
| 兑换 64 张    | 最多成功 64 次   |
| 第 65 次兑换   | 拒绝          |
| 取消剩余票据     | 剩余票据全部失效    |
| 兑换后再次使用旧票据 | 拒绝          |

特别测试：把票据通过箱子、漏斗、死亡掉落、玩家交易等方式移动后，再进行兑换。任何移动方式都不应该破坏数据库账目。

### **阶段 3：托管系统与 Vault**

这一阶段开始实现真正的经济闭环。

**代理任务**

1. 实现 `EscrowService`。
2. 实现原版物品托管。
3. 实现 ItemStack 序列化和反序列化。
4. 实现 Vault Economy Provider。
5. 实现虚拟货币托管。
6. 实现发行手续费。
7. 实现服务器财库记账。
8. 实现取消退款。
9. 实现发行失败补偿。
10. 为所有经济操作添加交易日志。

发行时的处理顺序应是：

```
检查玩家权限和参数
    ↓
计算托管总量与手续费
    ↓
检查背包物品及货币余额
    ↓
持久化发行事务
    ↓
扣除发行手续费
    ↓
扣除并保存托管物品
    ↓
扣除并保存托管货币
    ↓
创建 ACTIVE 批次
    ↓
发放票据物品
    ↓
完成发行事务
```

每一步都必须有失败补偿策略。

**固定手续费规则：**

```
tax:
  enabled: true
  issuance-fee: 10.0
  charge-per-voucher: true
  refundable: false
  reject-if-insufficient: true
```

在这个示例配置中，发行 64 张票据需要支付 640G 手续费。

但有一个需要提前解决的实现问题：Vault Economy Provider 不一定支持银行账户。财库实现必须检查银行账户功能是否可用；不能假设所有 Vault 经济插件都有同样的能力。

建议把手续费的收款方式抽象成：

```
interface TreasuryProvider {
    boolean deposit(UUID issuer, BigDecimal amount);
    boolean isAvailable();
}
```

首发可以支持配置指定的 Vault 银行账户；如果服务端经济插件不支持，则由管理员选择其他已实现的收款方式，或暂时禁用手续费功能。不能把插件内部记录的收入冒充为 Vault 实际账户余额。

验收标准：

- 托管资产数量与发行数量完全一致。
- 发行手续费按票据数量计算。
- 托管货币与手续费分别记录。
- 取消时只退还未兑换部分资产。
- 取消不退手续费。
- Vault 操作失败时，不允许出现无记录扣款。
- 经济操作异常时，能够恢复或进入人工核查状态。

### **阶段 4：完整票据规则**

**代理任务**

1. 实现 FREE 转让。
2. 实现 BOUND 指定兑换者。
3. 实现部分数量转让。
4. 实现整批取消。
5. 实现过期机制。
6. 实现交易历史。
7. 实现管理员查询和撤销。
8. 实现票据批次详情。

这里的部分转让是允许的，但部分兑换仍然不允许。

例如，玩家拥有 64 张 FREE 票据，可以转让 20 张给另一名玩家。转让完成后：

- 原玩家持有 44 张。
- 接收玩家持有 20 张。
- 数据库批次剩余兑换数量仍为 64。
- 不增加也不减少兑换额度。

对于 BOUND 模式，绑定 UUID 应当作用于整个批次。即使票据被转让给其他玩家，也只有绑定玩家能够兑换。

取消规则：

- 只能取消尚未兑换的批次剩余部分。
- 已兑换的奖励不追回。
- 退还未兑换部分的物品和货币。
- 已收取手续费不退还。
- 取消后复制票据和原票据都失效。

### **阶段 5：自定义物品支持**

这一阶段才引入 Oraxen 和 Nexo。

建议使用统一接口：

```
public interface CustomItemProvider {

    String getProviderName();

    boolean isAvailable();

    boolean isCustomItem(ItemStack item);

    String getItemId(ItemStack item);

    ItemStack createItem(String itemId, int amount);
}
```

实现：

```
CustomItemProvider
    ├── VanillaItemProvider
    ├── OraxenItemProvider
    └── NexoItemProvider
```

需要强调：**托管和恢复物品时，不能只保存 Oraxen/Nexo 的物品 ID。**

应该保存完整 ItemStack 序列化数据，同时可以额外保存：

- Provider 名称。
- 自定义物品 ID。
- 原始 Material。
- 序列化数据版本。

这样才能尽量保留附魔、Lore、属性、耐久、PDC 等数据。

验收标准：

- 没安装 Oraxen 时插件仍可正常启动。
- 没安装 Nexo 时插件仍可正常启动。
- 安装 Oraxen 后能够识别和发行对应物品。
- 安装 Nexo 后能够识别和发行对应物品。
- 自定义物品托管后能够恢复。
- 不能恢复的自定义物品进入异常处理流程，而不是静默替换为普通物品。

### **阶段 6：恢复机制、安全审计和正式发布**

这是正式上线前必须通过的阶段。

**代理任务**

1. 实现启动时交易恢复扫描。
2. 实现未完成发行事务恢复。
3. 实现未完成兑换事务恢复。
4. 实现未完成退款事务恢复。
5. 实现管理员人工核查命令。
6. 实现数据备份和数据库完整性检查。
7. 实现日志脱敏。
8. 编写故障注入测试。
9. 编写真实 Paper 服务器集成测试。
10. 编写发布说明和升级指南。

故障注入测试至少覆盖：

- 扣除物品后强制停止服务器。
- 扣除货币后强制停止服务器。
- 数据库写入后强制停止服务器。
- 兑换额度扣减后强制停止服务器。
- 奖励发放后强制停止服务器。
- 退款过程中强制停止服务器。
- 两名玩家同时兑换同一批次的最后一张票据。

验收标准：

- 不会因为重试而重复扣款。
- 不会因为复制票据而增加兑换额度。
- 不会因为并发兑换而超额发放。
- 不确定是否已发放的交易不会被自动重复发奖。
- 所有未完成交易都可以查询和处理。
- 数据库可以备份、恢复和升级。

## **7. 最终玩家命令设计**

第一版不必做 GUI，优先实现命令和右键交互。

| 命令                                   | 功能        |
| ------------------------------------ | --------- |
| `/myvoucher create`                  | 发行票据      |
| `/myvoucher list`                    | 查看自己的票据   |
| `/myvoucher info <id>`               | 查看批次信息    |
| `/myvoucher transfer <id> <玩家> <数量>` | 转让部分或全部票据 |
| `/myvoucher bind <id> <玩家>`          | 绑定兑换者     |
| `/myvoucher cancel <id>`             | 取消批次      |
| `/myvoucher history`                 | 查看交易历史    |
| `/myvoucher fee`                     | 查看发行手续费   |

管理员命令：

```
/myvoucher admin fee set <金额>
/myvoucher admin fee enable
/myvoucher admin fee disable
/myvoucher admin treasury
/myvoucher admin inspect <批次ID>
/myvoucher admin history <玩家>
/myvoucher admin recover <交易ID>
/myvoucher admin revoke <批次ID>
/myvoucher admin backup
```

管理员恢复命令不能直接强制补发奖励。必须先展示交易状态、已执行步骤和风险，再允许管理员执行对应的恢复动作。

## **8. AI 代理执行规则**

建议在仓库根目录放置一个 `AGENTS.md`，作为 OpenCode、其他代码代理或 IDE Agent 的长期项目规则。

下面是可以直接使用的内容：

```

# AGENTS.md — myVoucher Development Rules

## 1. Project Goal

Develop myVoucher, a standalone Minecraft Paper plugin.

Target:
- Paper 26.4.1
- Java 25
- Gradle Kotlin DSL
- SQLite initially
- Vault Economy
- Optional Oraxen and Nexo integrations

## 2. Mandatory Development Rules

1. Read docs/PRD.md and docs/ARCHITECTURE.md before implementing features.
2. Implement only the current assigned task.
3. Do not implement multiple development phases in one task.
4. Do not invent APIs, dependencies, or method signatures.
5. Verify third-party API compatibility against official documentation or the actual dependency.
6. Do not introduce unnecessary dependencies.
7. Do not use floating-point arithmetic for financial accounting.
8. Do not trust voucher item quantity or PDC as the authoritative balance.
9. Database records are authoritative for voucher status and redemption limits.
10. Every important operation must have a persistent transaction record.
11. Every retryable operation must be idempotent.
12. Never automatically repeat an uncertain reward delivery.
13. Never silently discard escrowed assets.
14. Never make Oraxen or Nexo mandatory dependencies.
15. Never disable security checks merely to make a test pass.

## 3. Architecture Rules

- Keep Bukkit/Paper API calls in appropriate platform-facing classes.
- Keep business logic in service classes.
- Keep database operations in repositories.
- Use interfaces for economy, treasury, and custom-item providers.
- Do not put all logic in the main plugin class.
- Do not perform blocking database operations on the server main thread.
- Perform inventory modifications on the appropriate server thread.
- Use database transactions for related database changes.
- Use operation IDs for issuance, redemption, transfer, and cancellation.
- Use database constraints as well as Java validation.

## 4. Voucher Security Invariants

- One batch UUID identifies one issuance batch.
- A batch has a fixed total quantity.
- remaining_quantity must never be negative.
- redeemed_quantity must never exceed total_quantity.
- Splitting and merging never change database quantities.
- Transferring never creates redemption capacity.
- Every successful redemption consumes exactly one unit.
- Every successful redemption has one unique redemption ID.
- Every redemption ID can create at most one reward claim.
- Cancelled batches cannot be redeemed.
- Bound batches can only be redeemed by the bound UUID.
- The database is authoritative, not the physical item.

## 5. Financial Rules

- Vault is the only player currency integration.
- Escrow currency and issuance fees must be accounted separately.
- Issuance fee is charged per voucher unit.
- Default suggested fee: 10G per voucher.
- Issuance fees are non-refundable.
- Transfer and redemption have no service fee.
- Cancellation refunds only unredeemed escrow assets.
- Do not assume Vault bank support exists.
- Do not silently treat internal treasury records as actual Vault deposits.

## 6. Testing Rules

For every task:

1. Add or update tests.
2. Run ./gradlew clean test.
3. Run ./gradlew build.
4. Fix all failures introduced by the task.
5. Report tests that cannot run and explain why.
6. Never claim a test passed unless it was actually executed.

Security-sensitive changes also require:
- Duplicate voucher tests.
- Concurrent redemption tests.
- Restart and recovery tests.
- Invalid PDC tests.
- Database failure tests.

## 7. Task Completion Report

At the end of each task, report:

- What was implemented.
- Files created or modified.
- Architecture decisions.
- Tests executed and results.
- Known limitations.
- Remaining risks.
- Suggested next task.

Do not start the next phase without explicit task assignment.

```

## **9. 如何给 AI 代理分配任务**

我建议使用下面的循环：

1. **分配一个明确任务**

   例如：创建项目骨架和 Gradle 配置。
2. **代理先检查现有代码**

   读取 `AGENTS.md`、PRD 和架构文档，确认现有实现。
3. **代理制定实现计划**

   说明要创建哪些文件、涉及哪些接口、有哪些风险。
4. **执行代码修改**

   只修改当前任务需要的部分。
5. **执行测试和构建**

   不允许跳过测试后直接宣布完成。
6. **检查 Git 差异并提交**

   确认没有意外修改，再创建一个有明确含义的提交。
7. **验收后进入下一任务**

   如果不通过，先修复，不继续堆叠新功能。

### **每次分配任务使用的提示词模板**

```

你现在负责 myVoucher Minecraft Paper 插件项目。

请先阅读：
- AGENTS.md
- docs/PRD.md
- docs/ARCHITECTURE.md
- docs/TEST_PLAN.md

当前任务：
[在这里填写一个具体任务]

执行要求：

1. 先检查现有代码，不要假设项目是空的。
2. 先提出实施计划，说明将修改的文件。
3. 只实现当前任务，不提前开发后续功能。
4. 遵守项目架构和安全不变量。
5. 对新增功能编写自动化测试。
6. 执行 ./gradlew clean test。
7. 执行 ./gradlew build。
8. 检查所有修改，修复本任务引入的问题。
9. 不得虚报测试结果。

完成后报告：
- 实现内容
- 修改文件
- 测试结果
- 未解决问题
- 风险
- 下一项建议任务

如果发现 PRD 或架构存在歧义，先指出问题，不要自行选择可能影响资产安全的实现。

```

## **10. 第一批可以直接执行的任务清单**

我建议把开发拆成这些小任务，按顺序交给代理：

| 任务编号 | AI 代理任务              | 完成标志       |
| ---- | -------------------- | ---------- |
| T001 | 创建 Gradle 项目骨架       | 能编译        |
| T002 | 创建插件入口和配置文件          | 能加载        |
| T003 | 实现命令注册和权限            | 命令可用       |
| T004 | 实现 SQLite 数据库管理器     | 数据库可用      |
| T005 | 实现数据库迁移              | 可升级        |
| T006 | 实现批次领域模型             | 单元测试通过     |
| T007 | 实现 VoucherRepository | CRUD 测试通过  |
| T008 | 实现票据物品工厂             | 可生成票据      |
| T009 | 实现票据验证器              | 能识别伪造及无效票据 |
| T010 | 实现原版物品发行             | 可以发行批次     |
| T011 | 实现单张兑换               | 每次兑换一张     |
| T012 | 实现兑换额度原子扣减           | 并发测试通过     |
| T013 | 实现交易日志和领取记录          | 有完整账目      |
| T014 | 实现批次取消               | 未兑换资产可退还   |
| T015 | 实现异常恢复框架             | 可处理未完成交易   |
| T016 | 实现 Vault 经济适配        | 货币可托管      |
| T017 | 实现固定手续费              | 按张收费       |
| T018 | 实现 FREE 转让           | 支持部分转让     |
| T019 | 实现 BOUND 绑定          | 指定玩家兑换     |
| T020 | 实现 Oraxen Provider   | 自定义物品可用    |
| T021 | 实现 Nexo Provider     | 自定义物品可用    |
| T022 | 实现完整集成测试             | 通过测试服务器验证  |
| T023 | 实现管理员恢复命令            | 可处理异常账目    |
| T024 | 发布测试版                | 生成可安装 JAR  |

这 24 项不需要一次性交给 AI。最好一项一项完成，尤其不要把 T010 到 T017 合并成一个任务，因为它们涉及物品、数据库和货币三个不同的状态系统。

## **11. 第一版 MVP 的范围控制**

为了避免开发周期失控，我建议把第一个可运行版本限制为：

**myVoucher MVP**

首个交付目标

**必须具备**

- 原版物品票据发行。
- 一次发行任意合理数量的票据。
- 同批次票据可以堆叠和拆分。
- 右键每次兑换一张。
- 数据库验证剩余兑换额度。
- 取消未兑换票据。
- 交易日志。
- SQLite 持久化。\
  **暂不包含**
- Vault 货币。
- 发行手续费。
- Oraxen、Nexo。
- BOUND 绑定。
- GUI。
- 跨服务器同步。
- MySQL。

为什么这样安排？

因为 MVP 首先要证明一个核心命题：

**玩家发行的可堆叠票据，即使被复制、拆分、转移，也不能突破数据库记录的兑换总量。**

这部分安全逻辑通过测试后，再接入 Vault 和自定义物品，后续就不会在复杂的资产操作中同时排查多个问题。

## **12. 交付物和版本规划**

| 版本      | 交付内容            |
| ------- | --------------- |
| `0.1.0` | 项目骨架、数据库、基础命令   |
| `0.2.0` | 原版物品批次票据 MVP    |
| `0.3.0` | 兑换安全、取消、恢复      |
| `0.4.0` | Vault、货币托管、手续费  |
| `0.5.0` | FREE / BOUND、转让 |
| `0.6.0` | Oraxen、Nexo     |
| `0.9.0` | 完整测试版           |
| `1.0.0` | 首个正式版本          |

版本号只是建议，不代表每个版本都必须发布到公开平台。

## **13. 我建议你现在实际开始的第一步**

不要先让 AI 写业务代码。先让它完成下面这三个文件：

1. `docs/PRD.md`：保存所有已经确认的业务规则。
2. `docs/ARCHITECTURE.md`：保存架构、模块边界、数据模型和安全不变量。
3. `AGENTS.md`：保存上面的代理执行规则。

然后执行 T001，建立项目骨架。

**还有一个非常重要的开发约束：** 目前第一版采用单个 Paper 服务器和 SQLite。如果以后计划多个 Minecraft 子服务器共享同一批票据，就必须改成集中式数据库并重新设计并发控制；SQLite 本地数据库不能直接作为多服务器共享账本。

参考资料：

- [PaperMC 开发环境与 Java 要求](https://docs.papermc.io/paper/getting-started/?utm_source=chatgpt.com)&#x20;

  [image](https://www.google.com/s2/favicons?domain=https://docs.papermc.io\&sz=32)

  PaperMC Docs+1

- [PaperMC 插件生命周期](https://docs.papermc.io/paper/dev/how-do-plugins-work/?utm_source=chatgpt.com)&#x20;

  [image](https://www.google.com/s2/favicons?domain=https://docs.papermc.io\&sz=32)

  PaperMC Docs

- [Oraxen Developer API](https://docs.oraxen.com/developers/api?utm_source=chatgpt.com)&#x20;

  [image](https://www.google.com/s2/favicons?domain=https://docs.oraxen.com\&sz=32)

  Oraxen Documentation



**我的建议是先完成 T001–T009，再让 AI 代理实现第一个可发行、可堆叠、可兑换的原版物品票据。** 这会是整个 myVoucher 项目最值得优先验证的技术核心。
