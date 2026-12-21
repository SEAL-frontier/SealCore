# AGENTS.md

SealCore is an all-in-one Economy SMP plugin (`sealmc.swe3tie.sealcore`) targeting both **Paper and Folia** from a single jar (`folia-supported: true`).

This file is the canonical specification for the repository. [README.md](README.md) covers player-facing features and setup; where prose differs from config/code below, trust config/code.

## Build, Test & Run Commands

- `./gradlew build` — compile, run JUnit 5 tests, and build `build/libs/SealCore-<version>-<branch>.<commit>.jar`.
- `./gradlew test` — run all unit tests.
- `./gradlew test --tests 'sealmc.swe3tie.sealcore.core.module.ModuleGraphTest'` — run one test class (append `.methodName` for one method).
- `./gradlew runServer` — Paper `1.21.11` smoke test in `run/`.
- `./gradlew runFolia` — Folia `26.2` smoke test in `run-folia/`.
- `./gradlew runServer -PtestPlugins=/path/to/plugins` (or `runFolia`) — also load `ExcellentEconomy*.jar`, `nightcore*.jar`, `PlaceholderAPI*.jar`, `packetevents*.jar`.
- `node reload-test.js` (inside `test-bot/`, requires `npm install`) — Mineflayer bot smoke test against `localhost:25565` (MC `26.2`) exercising `/sealcore debug` and `/sealcore reload`.

### Toolchain & Packaging Quirks
- Compiles on **JDK 25** with `--release 21` and `-Xlint:deprecation -Xlint:unchecked` against `paperApiVersion=1.21.11-R0.1-SNAPSHOT` (`gradle.properties`, `build.gradle.kts`). Never use Java 22+ APIs/syntax.
- Unit tests use pure JUnit 5 with **no MockBukkit**: keep testable logic decoupled from Bukkit/server singletons.
- Runtime dependencies (`HikariCP`, `sqlite-jdbc`, `mysql-connector-j`) are **not shaded**. Add any new runtime library to `runtimeLibraries` in `build.gradle.kts`, which expands `sealcore-libraries.txt` for `SealCoreLoader` (Paper `PluginLoader`) to resolve at boot.
- External plugin integrations (`ExcellentEconomy` — optionally a local `2.8.0-sealcore.N` build in `mavenLocal()`, `nightcore`, `PlaceholderAPI`, `packetevents`) are `compileOnly`. `src/main/resources/paper-plugin.yml` marks `ExcellentEconomy`, `PlaceholderAPI`, and `packetevents` as `load: BEFORE` and `required: false`.

## Architecture & Module Rules

- **Boot & reload order (`SealCore`)**: `ConfigService` → `SealScheduler` → `LangService` → `StorageService` → `HookManager` → `CommandService` → `ModuleManager`. Failures before `CommandService` disable the plugin. Register new `SealModule` implementations in `SealCore.onEnable()` before `modules.freeze()`.
- **Modules (`core/module`)**:
  - Override `requiredHooks()` and `dependsOn()`; `ModuleGraph` sorts enable order and `ModuleManager` isolates errors per module (`FAILED`, `MISSING_HOOK`, `MISSING_DEPENDENCY`).
  - Register module resources exclusively via `listen()`, `track()`, and `registerPlaceholders()` (exposes `%sealcore_<moduleId>_<params>%`) so runtime `/sealcore reload` and `/sealcore module disable` release them cleanly.
  - `SealSubmodule<P>` features toggle via `submodules.<id>.enabled` (default `true` if omitted) in the parent config, read `settings()`, and must register listeners/tasks through `parent`.
- **Scheduling (`SealScheduler`)**: Always use `global*`, `at*`, `entity*`, and `async*`. Never use `BukkitScheduler` or branch on Paper vs Folia; tick delays `< 1` are clamped to `1` for Folia compatibility.
- **Commands (`CommandService`)**: Paper's `LifecycleEvents.COMMANDS` fires **once at startup**. Modules call `core.commands().register(this::isActive, ...)` during enable; disabled modules keep commands registered but hidden/blocked via `requires`. Command name/alias edits require a restart. `CommandHideListener` hides/blocks `sealcore:*` prefixed commands for non-admins.
- **Hooks (`HookManager`)**: Isolate third-party plugin imports into dedicated classes (`ExcellentCurrencyService`, `PapiHook`, `WorthPacketListener`, `FakeLightning`) and guard calls with `core.hooks().isAvailable(Hook.*)` so missing hooks never cause `NoClassDefFoundError`. `core.hooks().currency()` may be `null`; modules reference currency keys (`money`, `shards`, `coins`, etc.) mapped in `config.yml`.
- **Storage (`StorageService`)**: Shared HikariCP pool (SQLite forces pool size `1` with WAL; MySQL/MariaDB uses configured pool). Use `storage.table(name)` for table-prefixing, `query`/`execute` for async `CompletableFuture` work (never block main/region threads), and `migrate(owner, List<Migration>)` only during module `onEnable()`. Storage config is restart-only.

## Config, Languages & Conventions

- **Module configs (`ConfigService`)**: Prefer `src/main/resources/modules/<id>/config.yml` (legacy `modules/<id>.yml` is only a fallback). Module-specific files (e.g. `prices.yml`, `gui/*.yml`, `shop/*.yml`) resolve via `resolveFile(relativePath)` under `modules/<id>/`.
- **YAML merging (`YamlFile`)**: Missing keys and comments are merged from bundled defaults on every load without overwriting user values. Declare user-editable maps in `freeSections` (e.g. `hooks.excellent-economy.currencies`, or `SealModule.freeSections()`) so deleted entries are not re-seeded.
- **Languages (`LangService`)**: All player-facing strings belong in `src/main/resources/languages/vi.yml` and `en.yml` (MiniMessage). `config.yml` defaults to `vi.yml`; `en.yml` is the fallback. Add new keys to both files (and register any new bundled language filename in `LangService.BUNDLED`). Keep all bundled YAML comments in Vietnamese only. `{PLACEHOLDER}` tokens auto-convert to MiniMessage tags; pass `Placeholder.unparsed(...)` for user-supplied text.
- **Economy patterns**: Parse shorthand command amounts (`10k`, `1.5m`, `2b`, `5t`, `1q`) via `MoneyFormat.parsePositiveAmount`, and send command syntax errors with `CommandUsage.send`.

## Git & PR Conventions

- **Commits**: Always leave a blank line after the commit message body and append:
  `Co-Authored-By: Claude Code <noreply@anthropic.com>`
- **Pull Requests**: Append this footer at the end of the PR description:
  `🤖 Generated with Claude Code`
