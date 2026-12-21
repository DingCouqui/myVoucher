# myVoucher

myVoucher is a standalone Minecraft Paper plugin where players escrow assets before issuing redeemable vouchers.

## Status

The project is in T003: the plugin entry point, `plugin.yml`, default configuration, Vault Economy detection, economy adapter boundary, the initial i18n message service/catalogs, and the `/myvoucher` / `/myvoucher help` command skeleton exist. The command surface and declared permission nodes are in place; voucher business logic, database schema, and money-moving operations are still deliberately absent.

At startup the plugin reads and validates `config.yml`, locates the Vault plugin and its registered `Economy` provider, and computes the effective currency scale. If the provider is not ready during plugin enable it rechecks once after all plugins finish enabling; if still unavailable the whole plugin disables itself. The JAR contains only myVoucher classes/resources — VaultAPI and the server-provided economy plugin are never bundled.

Real-server T002 acceptance passed on the local Paper 26.4.1 (build 73) test server:

- With Vault 1.7.3 and EssentialsX 2.22.0: myVoucher detected `EssentialsX Economy`; the provider reported `fractionalDigits=-1`, so the effective currency scale fell back to the configured default `2`; myVoucher enabled and later disabled cleanly.
- With the EssentialsX jar temporarily removed: Vault loaded but no Economy provider was registered; myVoucher logged the reason and disabled itself as required.
- Note: EssentialsX 2.22.0 logs `You are running an unsupported server version!` once on Paper 26.4.1 while still hooking Vault Economy and completing startup. This is an EssentialsX compatibility warning to keep in view when real economy operations are tested in later stages.

Real-server T003 acceptance also passed: the console ran `/myvoucher`, `/myvoucher help`, an unknown subcommand, and a MiniMessage-tag-shaped unknown input. Help and error output was in the configured default `zh_CN`; input text was rendered literally instead of being interpreted as formatting. MockBukkit tests cover `zh_CN`, `en_US`, fallback locales, permissions, tab completion, catalog validation, placeholder escaping, and metadata declarations.

## Requirements

- JDK 25. The Gradle Java toolchain is pinned to 25 and can be provisioned automatically by the Foojay resolver when network access permits; otherwise install a JDK 25 locally.
- Network access to Maven Central, the PaperMC repository and JitPack for dependency resolution.

## Build

```powershell
.\gradlew.bat clean test
.\gradlew.bat build
```

On Unix-like systems use `./gradlew clean test` and `./gradlew build`.

The built artifact is written to `build/libs/myVoucher-0.1.0-SNAPSHOT.jar`. It carries `plugin.yml` and `config.yml` and is loadable once placed beside a running Vault plugin with an enabled economy provider. Voucher behavior is still intentionally absent until later tasks.

## Documentation

- [Product requirements](docs/PRD.md)
- [Architecture](docs/ARCHITECTURE.md)
- [Glossary](GLOSSARY.md)
- [Architecture decision records](docs/adr)
- [Agent development rules](AGENTS.md)

## Notes

- The project uses JUnit Jupiter 6.1.3 because the current MockBukkit 26.3 line requires it.
- Main code compiles against Paper API `26.4.1.build.81-alpha`. MockBukkit's newest published artifact (`4.134.1`) validates that its test runtime is Paper API `26.3.build.272-stable`, so the MockBukkit test classpaths are temporarily pinned to that exact matching API. Current tests use MockBukkit and fake Vault/Economy services for lifecycle and detection; real Paper 26.4.1 + Vault + EssentialsX behavior still needs server-side integration tests; remove this split once MockBukkit publishes a 26.4 line.
- The build was verified with Microsoft Build of OpenJDK 25.0.5.1 and Gradle 9.6.1.
- VaultAPI, Vault, EssentialsX and any other economy provider are runtime server dependencies and are not bundled; main code imports only the Vault public economy API.
- The initial i18n message service and bundled `zh_CN` / `en_US` catalogs are implemented for commands. Voucher item name/Lore localization will be added together with the item features.

## Local test server

A workspace-local Paper test server may exist at `TEST/Paper-26.4.1/`; it is ignored by Git and is not part of the distributable.

- Paper 26.4.1 build 73 Alpha, bundled Azul Zulu Java 25.0.5.1, listening on `127.0.0.1:25565`.
- Offline mode, creative superflat world, no spawn protection. Follow its own usage notes.
- For local acceptance testing, `plugins/` now contains `Vault.jar` (Vault 1.7.3, SHA-256 verified) and `EssentialsX-2.22.0.jar` (EssentialsX 2.22.0, checksum verified against the GitHub release digest). EssentialsX includes the Economy service.
- First launch asks the operator to accept the Minecraft EULA; do not accept it on the owner's behalf.

## License

myVoucher is licensed under the **GNU General Public License v3.0 only** (`GPL-3.0-only`). See [LICENSE](LICENSE) for the complete license text.
