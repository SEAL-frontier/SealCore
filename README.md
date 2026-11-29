<div align="center">

# 🦭 SealCore

**All-in-one modular Economy SMP core plugin for Paper and Folia**

[![Platform](https://img.shields.io/badge/Platform-Paper%20%7C%20Folia-blue?style=flat-square)](https://papermc.io)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.21.11%2B-brightgreen?style=flat-square)](https://papermc.io)
[![Java](https://img.shields.io/badge/Java-21%2B-orange?style=flat-square)](https://adoptium.net)
[![License](https://img.shields.io/badge/License-MIT-lightgrey?style=flat-square)](LICENSE)

</div>

---

## 📖 Overview

**SealCore** is a modular core plugin built from the ground up for **Economy SMP** servers, running on both **Paper** and **Folia** from a single JAR (`folia-supported: true`).

Every gameplay system lives in an isolated, runtime-toggleable module with unified region-aware scheduling, versioned SQL migrations (SQLite / MySQL / MariaDB), MiniMessage localization, and zero-overhead optional plugin hooks.

---

## ✨ Features

### 💰 Economy (`economy`)
- **Sell GUI (`/sell`)**: Drag-and-drop selling with live title value previews, full Shulker Box and Bundle support, and safe item return on unsellable items or failed deposits.
- **Sell Multipliers (`/sell multiplier`)**: Category-based progression milestones (Crops, Ores, Mobs, Natural, Tools, Fish, Books, Potions, Blocks) that permanently boost sell payouts.
- **Sell History (`/sell history`)**: Paginated, sortable, and filterable GUI backed by persistent SQL storage.
- **Server Shop (`/shop`)**: Categorized shop menus (`modules/economy/shop/*.yml`) with a flexible quantity selector, multi-currency support (`money`, `shards`, key rewards), and inventory/balance guards.
- **Item Worth (`/worth` & Packet Lore)**: Paginated worth browser plus client-side item worth lore injected via PacketEvents without modifying server-side item NBT.
- **Payments & Balances (`/balance`, `/pay`)**: Shorthand amount parsing (`10k`, `1.5m`, `2b`, `5t`), configurable limits and cooldowns, and offline payment notifications delivered on join.

### ⚔️ Combat (`combat`)
- **PvP Combat Tagging**: Configurable combat timer with live actionbar countdowns, resolving players from melee, projectiles, TNT, area effect clouds, and lightning.
- **Command Blocking**: Blocks configurable teleport/escape commands (including namespaced variants like `/essentials:spawn`) while tagged.
- **Anti-Combat-Log**: Punishes players who disconnect during combat (`punish-quit`), crediting the last attacker with the kill and loot drops, plus optional client-side PacketEvents lightning visible only to the combatants.
- **Kill Rewards**: Configurable currency rewards (default: `shards`) with SQL-persisted per-killer/victim cooldowns.

### ⚙️ Core Engine
- **Paper & Folia Native**: Unified region, entity, global, and async scheduling with zero `BukkitScheduler` usage.
- **Runtime Module Management**: Enable, disable, or reload individual modules and configurations at runtime via `/sealcore reload` and `/sealcore module`.
- **Auto-Merging YAML Configs**: Missing keys and comments are restored from bundled defaults on load while preserving user values and user-owned sections.
- **Multi-Language MiniMessage**: Bundled English (`en.yml`) and Vietnamese (`vi.yml`) translations with automatic fallback and PlaceholderAPI support.
- **Lightweight Packaging**: Runtime libraries (`HikariCP`, `sqlite-jdbc`, `mysql-connector-j`) are resolved at server boot via Paper's `PluginLoader` instead of inflating the plugin JAR.

---

## 🗺️ Roadmap

- [x] **economy** — `/sell`, `/sell multiplier`, `/sell history`, `/shop`, `/worth`, packet worth lore, `/balance`, `/pay`
- [x] **combat** — PvP combat tagging, command blocking, combat-log punishment, fake lightning, kill rewards
- [ ] **shards** — AFK shard rewards & custom Amethyst gear
- [ ] **auction** — Player-to-player auction house
- [ ] **bounty** — Player bounty hunting system
- [ ] **duel** — 1v1 PvP arenas with optional item stakes
- [ ] **home** — Rank-based personal `/sethome` & `/home`
- [ ] **stats** — Survival statistics & leaderboards
- [ ] **spawner** — Virtual spawners for lag-free grinding
- [ ] **team** — Player teams / guilds & shared perks
- [ ] **teleport** — `/warp`, `/tpa`, `/tpahere`, `/spawn`, `/back`

---

## 🛡️ Commands & Permissions

| Command | Description | Default Permission |
| --- | --- | --- |
| `/balance [player]` (`/bal`) | Check your or another player's balance | `sealcore.economy.balance`, `sealcore.economy.balance.others` |
| `/pay <player> <amount>` | Send money (supports `10k`, `1.5m`, etc.) | `sealcore.economy.pay` (`sealcore.economy.pay.bypass`) |
| `/sell [multiplier \| history]` (`/sel`) | Open the sell GUI, multiplier progression, or history | `sealcore.economy.sell` |
| `/worth` | Open the item worth browser GUI | `sealcore.economy.worth` |
| `/shop` | Open the server shop GUI | `sealcore.economy.shop` |
| `/sealcore version` (`/sc`) | Display plugin and server version | *(everyone)* |
| `/sealcore reload` | Reload configs, languages, hooks, and module toggles | `sealcore.command.reload` |
| `/sealcore debug` | Show hook, storage, language, and module diagnostics | `sealcore.command.debug` |
| `/sealcore module <list\|enable\|disable\|reload> [id]` | Manage modules at runtime | `sealcore.command.module` |

- `sealcore.admin` *(default: `op`)* grants all admin subcommands and bypass permissions (`sealcore.combat.bypass`, `sealcore.economy.pay.bypass`).
- Player economy permissions (`balance`, `pay`, `sell`, `shop`, `worth`) default to `true`.

---

## 🧩 PlaceholderAPI

When **PlaceholderAPI** is installed, SealCore registers the `%sealcore_<module>_<param>%` expansion:

- `%sealcore_economy_balance%` / `%sealcore_economy_money%` — Standard formatted balance
- `%sealcore_economy_balance_compact%` / `%sealcore_economy_balance_formatted%` — Compact formatted balance (`1.5M`)
- `%sealcore_combat_in_combat%` — `true` or `false`
- `%sealcore_combat_time_left%` — Remaining combat seconds (`0` when out of combat)

---

## 🚀 Installation

### Requirements
- **Server**: Paper or Folia `1.21.11+`
- **Java**: Java `21+`
- **Optional Integrations** *(recommended)*:
  - **ExcellentEconomy** — Currency provider required for the `economy` module and combat kill rewards.
  - **PacketEvents** — Enables client-side worth lore and combat-log lightning effects.
  - **PlaceholderAPI** — Enables SealCore placeholders and placeholder parsing in messages/GUIs.

### Setup
1. Place `SealCore-*.jar` (and any integrations above) into your server's `plugins/` folder.
2. Start the server once to generate default files under `plugins/SealCore/`:
   ```text
   plugins/SealCore/
   ├── config.yml
   ├── data/
   ├── languages/
   │   ├── en.yml
   │   └── vi.yml
   └── modules/
       ├── combat/config.yml
       └── economy/
           ├── config.yml
           ├── prices.yml
           ├── gui/
           └── shop/
   ```
3. Configure your language (`en.yml` or `vi.yml`), database (`sqlite` or `mysql`), and module settings, then run `/sealcore reload` (storage backend and command name/alias edits require a restart).

---

## 🛠️ Building from Source

SealCore compiles with **JDK 25** targeting **Java 21** bytecode (`--release 21`) against Paper API `1.21.11`.

```bash
# Compile, run JUnit 5 unit tests, and build build/libs/SealCore-*.jar
./gradlew build

# Run unit tests only
./gradlew test

# Launch local smoke-test servers (optionally pass -PtestPlugins=/path/to/plugins)
./gradlew runServer
./gradlew runFolia
```

---

## 📄 License

Licensed under the [MIT License](LICENSE).
