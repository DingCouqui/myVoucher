# AGENTS.md — myVoucher Development Rules

myVoucher is a standalone Minecraft Paper plugin: players escrow real assets, then issue stackable vouchers that holders redeem for a fixed reward bundle. The repository's docs are the contract; the code follows them.

## Read before acting

- **Product behavior, commands, scope, phase gates:** read [docs/PRD.md](docs/PRD.md).
- **Data model, transaction journal, recovery, Vault boundary, threading, item identity:** read [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md).
- **Task order and version planning:** consult [docs/TASKS.md](docs/TASKS.md) when choosing or scoping a task.
- **Test expectations:** read the relevant cases in [docs/TEST_PLAN.md](docs/TEST_PLAN.md) before changing behavior or security-sensitive flows.
- **Security and incident handling:** consult [docs/SECURITY.md](docs/SECURITY.md) and [docs/RECOVERY.md](docs/RECOVERY.md) when touching permissions, Vault/money steps, recovery, backups, or audit behavior.
- **Names and vocabulary:** use [GLOSSARY.md](GLOSSARY.md) terms exactly. They are Chinese canonical terms; keep new or edited docs in Chinese and code identifiers in English.
- **Binding decisions behind counterintuitive behavior:** read the relevant record in [docs/adr](docs/adr) before changing that area:
  - issuance, expiry, admin authority: [ADR-0001](docs/adr/0001-issuer-cannot-cancel-after-issuance.md), [ADR-0006](docs/adr/0006-administrators-only-audit-and-recover.md), [ADR-0008](docs/adr/0008-uncertain-deliveries-need-explicit-admin-resolution.md)
  - FREE bearer vouchers and transfer logs: [ADR-0002](docs/adr/0002-free-vouchers-are-bearer-instruments.md)
  - currency escrow, treasury, Vault availability: [ADR-0003](docs/adr/0003-currency-escrow-is-a-ledger-liability.md), [ADR-0005](docs/adr/0005-fees-go-to-a-real-vault-treasury.md), [ADR-0009](docs/adr/0009-vault-is-a-hard-dependency.md)
  - overflow delivery and escrowable items: [ADR-0004](docs/adr/0004-overflow-drops-are-normal-delivery.md), [ADR-0007](docs/adr/0007-only-round-trip-items-can-be-escrowed.md)

If code, PRD, ARCHITECTURE, GLOSSARY, or an ADR disagree, stop and report the contradiction. Resolve the docs with the user before implementing a choice.
If a requirement is ambiguous in a way that could affect asset safety, report it before editing; do not silently pick an interpretation.

## Workflow

1. Inspect the current repository and the docs above. Never assume the tree is empty or that a previous task was completed.
2. Plan the task: state which files, interfaces, data, and risks it touches before editing.
3. Implement only the explicitly assigned task or phase. Do not build later-phase features early.
4. Verify every third-party API, dependency, or version against official documentation or the actual resolved dependency. Do not invent method names.
5. Add or update automated tests for every behavior change. Run `./gradlew clean test` and `./gradlew build` (use `gradlew.bat` on Windows). Report tests that could not run and why. A test is not passed until it was actually executed.
6. Review the final diff for unrelated edits and security regressions. When Git exists, make one focused commit per completed assigned task with a meaningful message.
7. Report: what was implemented; files created or modified; architecture decisions and any doc updates; tests executed and their results; known limitations and remaining risks; suggested next task.

Do not start the next phase or task without explicit assignment. For a docs-only task, the Gradle commands do not apply.

## Non-negotiable rules

- The database is authoritative for voucher terms, quota, escrow obligations, fee receipts, claims, and recovery state. The voucher item, its count, lore, and PDC are identifiers or presentation only.
- Persist the intent before every external side effect (Vault, inventory, drops). Record its outcome after. An unknown outcome becomes `RECOVERY_REQUIRED`; never automatically replay it. A failed attempt with possible effects enters the same audited recovery path.
- Give issuance, redemption, expiry, claim, and recovery durable operation IDs/idempotency records. Retrying or recovering resumes the original operation; never mint a new transaction to bypass a uniqueness conflict.
- Each successful redemption consumes exactly one voucher item and one quota under one unique `redemption_id`, creates exactly one reward claim, and automatically delivers the whole reward bundle once. Only an audited ADR-0008 admin resolution of an uncertain step may authorize one extra attempt. Splitting, merging, copying, and transferring vouchers never change quota or escrow.
- After issuance, batch terms are immutable. Only expiry ends unredeemed rights. Implement no issuer cancellation; administrators audit and recover existing operations only, under ADR-0006/ADR-0008.
- Keep fees and escrow strictly separate. Use integer minor units for ledger amounts; no floating-point arithmetic in domain or persistence. Convert at the Vault boundary only, using the batch's recorded scale.
- Vault and its economy provider are required for the plugin to enable. Oraxen and Nexo are optional soft-dependency adapters; their absence must not break startup.
- Access economy only through the Vault API. Never import or depend on EssentialsX, XConomy, or other concrete economy plugin classes. Vault and its economy provider are server runtime dependencies: never bundle or shade them into `myVoucher.jar`. Acceptance starts with EssentialsX Economy as the test provider; add other providers only after that compatibility is verified.
- Only round-trip-verified item stacks may enter item escrow. If a stored item cannot be restored, enter recovery; never substitute a lookalike.
- All player-visible text goes through the i18n message service. Every new or changed message key exists in both bundled `zh_CN` and `en_US` catalogs with the same named placeholders. Stable identifiers (commands, permissions, config keys, PDC keys, DB states, error codes) stay untranslated. Voucher name/Lore text is rendered from the server default locale at issuance and never re-rendered per viewer.
- Keep Bukkit/Paper and Vault calls in their adapter layers. Domain and services depend on interfaces for economy, treasury, and custom-item providers. Inventory and world changes happen on the server main thread; blocking JDBC never does. Follow the journal and thread boundaries in ARCHITECTURE.md.
- All related database changes use a SQLite transaction. Quota changes use the conditional update and row-count check from ARCHITECTURE.md; add database constraints as well as Java validation.
- Do not silently discard, round, or reassign escrowed assets. Do not introduce a dependency that is not needed. Do not disable or weaken a security check to make a test pass.

## Code shape

- Use the package layout in ARCHITECTURE.md under the stable root package `dev.myvoucher`: `bootstrap`, `config`, `i18n`, `command`, `listener`, `service`, `domain`, `repository`, `database`, `economy`, `item`, `escrow`, `recovery`, `integration/oraxen`, `integration/nexo`, `util`.
- Services orchestrate operations and journal steps. Repositories own SQL. Adapters own Paper, Vault, and custom-item API calls. Keep `MyVoucherPlugin` limited to bootstrap and wiring.
- Update GLOSSARY.md when a domain term is resolved or sharpened. Add or amend an ADR only for a hard-to-reverse, surprising decision with a real trade-off.
- Read the relevant milestone in PRD.md before each task. A phase's exit criteria are its definition of done.
