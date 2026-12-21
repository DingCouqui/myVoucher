# 更新日志

本项目的重要变化记录在此。格式参考 Keep a Changelog；项目当前尚未发布正式版本。

## [Unreleased]

### Added

- T001：Gradle Kotlin DSL 项目骨架、Java 25 Toolchain、Gradle 9.6.1 Wrapper、Paper API 26.4.1 编译基线、SQLite JDBC/HikariCP 与测试依赖。
- T002：插件入口、`plugin.yml`、默认配置、Vault 经济依赖检测、经济接口边界与启动/关闭生命周期。
- T003：`/myvoucher` 与 `/myvoucher help` 命令、权限节点声明、Tab 补全、`zh_CN`/`en_US` 消息目录与本地化服务。
- T004：SQLite `DatabaseManager`、HikariCP 单连接池、WAL/外键/busy_timeout/FULL 同步配置、事务 API、异步启动与停服关闭；插件 JAR 开始打包 SQLite JDBC 与 HikariCP。
- T005：`MigrationManager`、`Migration`、SQL 脚本拆分器与 V001 初始 schema（批次、奖励包、交易/步骤、领取/到期 claim、物品/货币托管、财库、转让日志、审计、设置）；迁移记录写入 `schema_version` 并在每个迁移的单个 SQLite 事务中执行。
- T006：`dev.myvoucher.domain` 不可变领域模型：`Money`、`RewardBundle`/`RewardItem`（`ItemReward`、`CurrencyReward`）、`VoucherBatch`、`VoucherMode`、`BatchStatus`、`RedemptionClaim`、`ExpiryRefundClaim`、`EscrowObligation`；覆盖金额精度、数量守恒、模式绑定、到期、领取状态与防御性拷贝校验。
- T007：`dev.myvoucher.repository` 接口与 `dev.myvoucher.database` 的 SQLite 实现：批次/奖励/初始托管激活、条件额度扣减与 OPEN claim 原子创建、到期状态推进、交易与步骤日志、兑换/到期 claim、托管释放、财库、审计、尽力转让日志与持久设置；启动迁移后通过 `MyVoucherPlugin.repositories()` 暴露 `Repositories` 聚合。
- 文档体系：PRD、架构、术语表、ADR、测试计划、安全、恢复、数据库实施说明、任务与版本路线图。
- 仓库治理：Git 初始化、`.gitignore`、`.gitattributes` 与 GPL-3.0-only 许可证。

### Known Limitations

- 尚未实现兑换券业务服务、物品工厂/验证器、托管业务服务、Vault 扣款/入账、命令业务与恢复流程；Repository 只提供持久化与原子原语，不调度外部副作用。
- `mockbukkit-v26.3` 与 Paper API 26.4.1 的临时测试版本差异；真实 Paper 集成测试仍以 26.4.1 为准。
- EssentialsX 2.22.0 在 Paper 26.4.1 上会记录一次不受支持的服务端版本提示，需在后续经济业务验收中持续验证。
