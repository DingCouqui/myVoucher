# 没有可用的 Vault 经济时插件不启用

Vault 及其经济服务是 myVoucher 启用时的硬性前提：插件启动时若 Vault 未安装或经济提供者不可用，就拒绝启用整个插件，而不是让纯物品批次单独运行。这样只保留一套运行与恢复形态，不维护“无 Vault”模式下的另一套行为；费用和货币奖励也永远不会因为经济服务缺席而被悄悄跳过。

## Consequences

- 即使某台服务器只打算发行纯物品奖励并禁用手续费，也必须安装并启用 Vault 及其经济插件。
- 管理员应先修复 Vault 或经济插件，再让 myVoucher 启用。
- VaultAPI 只作为编译期 API；Vault 插件和经济提供者由服务器运行环境提供，不得打包进 `myVoucher.jar`。
- myVoucher 只通过 Vault 公开 API 访问经济，不直接引用 EssentialsX、XConomy 等具体经济插件的类。开发验收先用 EssentialsX Economy 验证 Vault 兼容性，再考虑其他 Provider。
