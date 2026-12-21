# myVoucher

myVoucher is a standalone Minecraft Paper plugin where players escrow assets before issuing redeemable vouchers.

## Status

The project is in T007: the plugin entry point, `plugin.yml`, default configuration, Vault Economy detection, economy adapter boundary, the initial i18n message service/catalogs, `/myvoucher` / `/myvoucher help`, the SQLite `DatabaseManager`, the versioned initial schema migration system, the immutable domain model types, and the repository layer exist. The command surface and declared permission nodes are in place; voucher business services, item factories/validators, and money-moving operations are still deliberately absent.

At startup the plugin reads and validates `config.yml`, locates the Vault plugin and its registered `Economy` provider, and computes the effective currency scale. If the provider is not ready during plugin enable it rechecks once after all plugins finish enabling; if still unavailable the whole plugin disables itself. The JAR bundles myVoucher with SQLite JDBC and HikariCP — VaultAPI and the server-provided economy plugin are never bundled.

After the economy boundary is ready, `DatabaseManager` opens the configured SQLite file asynchronously on a dedicated `myVoucher-database` thread using HikariCP (WAL, foreign keys, `synchronous=FULL`, busy timeout). `MigrationManager` then applies pending versioned migrations; V001 creates the complete initial logical schema and records its version in `schema_version`. On disable, the plugin waits for the pool to shut down.

Real-server T002 acceptance passed on the local Paper 26.4.1 (build 73) test server:

- With Vault 1.7.3 and EssentialsX 2.22.0: myVoucher detected `EssentialsX Economy`; the provider reported `fractionalDigits=-1`, so the effective currency scale fell back to the configured default `2`; myVoucher enabled and later disabled cleanly.
- With the EssentialsX jar temporarily removed: Vault loaded but no Economy provider was registered; myVoucher logged the reason and disabled itself as required.
- Note: EssentialsX 2.22.0 logs `You are running an unsupported server version!` once on Paper 26.4.1 while still hooking Vault Economy and completing startup. This is an EssentialsX compatibility warning to keep in view when real economy operations are tested in later stages.

Real-server T003 acceptance also passed: the console ran `/myvoucher`, `/myvoucher help`, an unknown subcommand, and a MiniMessage-tag-shaped unknown input. Help and error output was in the configured default `zh_CN`; input text was rendered literally instead of being interpreted as formatting. MockBukkit tests cover `zh_CN`, `en_US`, fallback locales, permissions, tab completion, catalog validation, placeholder escaping, and metadata declarations.

Real-server T004 acceptance passed: myVoucher enabled with the existing older `config.yml` (new `database.*` keys fell back to defaults), opened `plugins/myVoucher/data/myvoucher.db` asynchronously on `myVoucher-database`, kept `/myvoucher help` working, and shut the Hikari pool down cleanly on server stop. After stop the database file could be opened exclusively, confirming no lingering file handle.

Real-server T005 acceptance passed with the same test flow: the startup log reported `schemaVersion=1, appliedMigrations=1` against the pre-T004 empty database file, the V001 tables were created, and the test server stopped cleanly.

T006 is covered by domain unit tests (no server interaction): exact minor-unit money parsing and arithmetic, non-empty reward bundles, defensive item snapshot copies, batch quantity/mode/expiry invariants, claim lifecycles, and item/currency escrow obligations. `dev.myvoucher.domain` has no Bukkit or Vault dependency.

T007 adds repository round-trip, unique/foreign-key/check-constraint, conditional-update and transaction-rollback tests against real SQLite. The plugin constructs the `Repositories` aggregate only after migrations finish; `MyVoucherPlugin.repositories()` is cleared on disable. Repositories intentionally expose no generic delete for immutable batch terms or append-only audit/transfer logs.

Real-server T007 startup smoke passed with the existing V001 database: myVoucher reported `schemaVersion=1, appliedMigrations=0`, constructed the repository aggregate, kept `/myvoucher help` available, and completed the Hikari pool shutdown cleanly. No repository business command is exposed yet; the unit/integration tests above exercise CRUD and transactional behavior directly.

## Requirements

- JDK 25. The Gradle Java toolchain is pinned to 25 and can be provisioned automatically by the Foojay resolver when network access permits; otherwise install a JDK 25 locally.
- Network access to Maven Central, the PaperMC repository and JitPack for dependency resolution.

## Build

```powershell
.\gradlew.bat clean test
.\gradlew.bat build
```

On Unix-like systems use `./gradlew clean test` and `./gradlew build`.

The built artifact is written to `build/libs/myVoucher-0.1.0-SNAPSHOT.jar`. Shadow packages SQLite JDBC and HikariCP (plus native SQLite binaries) into the JAR; Paper API, VaultAPI and economy providers stay server/environment dependencies. Voucher behavior is still intentionally absent until later tasks.

## Installation

1. Build the JAR as described above.
2. Install **Vault** and an enabled Vault economy provider on a Paper 26.4.1 server. The acceptance baseline uses **EssentialsX Economy**; neither Vault nor the provider is bundled into `myVoucher.jar`.
3. Stop the server, place `myVoucher-0.1.0-SNAPSHOT.jar` in `plugins/`, and start the server.
4. Check the console for a line like `myVoucher enabled: economy provider=EssentialsX Economy, ..., effectiveCurrencyScale=2`. If Vault or its economy provider is unavailable, myVoucher disables itself and logs the reason.
5. Edit `plugins/myVoucher/config.yml` if needed, then restart (or reload according to your server workflow). At T003 the available command is `/myvoucher` / `/myvoucher help`.

## Documentation

- [Product requirements](docs/PRD.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Glossary](GLOSSARY.md)
- [Architecture decision records](docs/adr)
- [Test plan](docs/TEST_PLAN.md)
- [Security model](docs/SECURITY.md)
- [Recovery and manual review runbook](docs/RECOVERY.md)
- [Database implementation notes](docs/DATABASE.md)
- [Tasks and version roadmap](docs/TASKS.md)
- [Changelog](docs/CHANGELOG.md)
- [Agent development rules](AGENTS.md)

## Notes

- The project uses JUnit Jupiter 6.1.3 because the current MockBukkit 26.3 line requires it.
- Main code compiles against Paper API `26.4.1.build.81-alpha`. MockBukkit's newest published artifact (`4.134.1`) validates that its test runtime is Paper API `26.3.build.272-stable`, so the MockBukkit test classpaths are temporarily pinned to that exact matching API. Current tests use MockBukkit and fake Vault/Economy services for lifecycle, detection, commands and i18n; bootstrap/command behavior was also verified on a real Paper 26.4.1 + Vault + EssentialsX server. Later business behavior still requires real-server integration tests; remove this split once MockBukkit publishes a 26.4 line.
- The build was verified with Microsoft Build of OpenJDK 25.0.5.1 and Gradle 9.6.1.
- VaultAPI, Vault, EssentialsX and any other economy provider are runtime server dependencies and are not bundled; main code imports only the Vault public economy API.
- SQLite JDBC and HikariCP are bundled runtime dependencies. SLF4J is supplied by the Paper server and excluded from the plugin JAR.
- The initial i18n message service and bundled `zh_CN` / `en_US` catalogs are implemented for commands. Voucher item name/Lore localization will be added together with the item features.

## Local test server

A workspace-local Paper test server may exist at `TEST/Paper-26.4.1/`; it is ignored by Git and is not part of the distributable.

- Paper 26.4.1 build 73 Alpha, bundled Azul Zulu Java 25.0.5.1, listening on `127.0.0.1:25565`.
- Offline mode, creative superflat world, no spawn protection. Follow its own usage notes.
- For local acceptance testing, `plugins/` now contains `Vault.jar` (Vault 1.7.3, SHA-256 verified) and `EssentialsX-2.22.0.jar` (EssentialsX 2.22.0, checksum verified against the GitHub release digest). EssentialsX includes the Economy service.
- First launch asks the operator to accept the Minecraft EULA; do not accept it on the owner's behalf.

## License

myVoucher is licensed under the **GNU General Public License v3.0 only** (`GPL-3.0-only`). See [LICENSE](LICENSE) for the complete license text.

## References

- [PaperMC development documentation](https://docs.papermc.io/paper/getting-started/)
- [Paper plugin lifecycle](https://docs.papermc.io/paper/dev/how-do-plugins-work/)
- [Paper plugin.yml reference](https://docs.papermc.io/paper/dev/plugin-yml/)
- [Vault API repository](https://github.com/MilkBowl/VaultAPI)
- [Oraxen developer API](https://docs.oraxen.com/developers/api)
- [EssentialsX downloads](https://essentialsx.net/downloads)
