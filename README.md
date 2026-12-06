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

## ✨ Modules

- **💰 Economy (`economy`)** — Drag-and-drop `/sell` GUI (Shulker/Bundle support & multipliers), SQL `/sell history`, categorized `/shop`, `/worth` + PacketEvents lore, and `/balance` / `/pay`.
- **⚔️ Combat (`combat`)** — PvP combat tagging with actionbar countdown, escape-command blocking, anti-combat-log drops + client-side lightning, and SQL-cooldown kill rewards.
- **🧭 Teleport (`teleport`)** — Shared 5s warmup, `/rtp` (3-row GUI, live world-border & Nether/End safety, background spot cache), `/tpa` / `/tpahere` / `/tpaccept` / `/tpcancel` GUIs, and `/warp` with per-warp aliases and bypass worlds.
- **⚙️ Core Engine** — Paper & Folia native scheduling, runtime module/submodule toggles (`/sealcore reload`), auto-merging YAML configs, `en.yml`/`vi.yml` MiniMessage localization, and `PluginLoader` library resolution.

---

## 🗺️ Roadmap

- [x] **economy** — `/sell`, `/sell multiplier`, `/sell history`, `/shop`, `/worth`, packet worth lore, `/balance`, `/pay`
- [x] **combat** — PvP combat tagging, command blocking, combat-log punishment, fake lightning, kill rewards
- [x] **teleport** — `/rtp`, `/tpa`, `/tpahere`, `/tpaccept`, `/tpcancel`, `/warp` (shared 5s warmup)
- [ ] **shards** — AFK shard rewards & custom Amethyst gear
- [ ] **auction** — Player-to-player auction house
- [ ] **bounty** — Player bounty hunting system
- [ ] **duel** — 1v1 PvP arenas with optional item stakes
- [ ] **home** — Rank-based personal `/sethome` & `/home`
- [ ] **stats** — Survival statistics & leaderboards
- [ ] **spawner** — Virtual spawners for lag-free grinding
- [ ] **team** — Player teams / guilds & shared perks

---

## 🛡️ Commands & Permissions

| Command | Description | Default Permission |
| --- | --- | --- |
| `/balance [player]` (`/bal`) | Check your or another player's balance | `sealcore.economy.balance`, `sealcore.economy.balance.others` |
| `/pay <player> <amount>` | Send money (supports `10k`, `1.5m`, etc.) | `sealcore.economy.pay` (`sealcore.economy.pay.bypass`) |
| `/sell [multiplier \| history]` (`/sel`) | Open the sell GUI, multiplier progression, or history | `sealcore.economy.sell` |
| `/worth` | Open the item worth browser GUI | `sealcore.economy.worth` |
| `/shop` | Open the server shop GUI | `sealcore.economy.shop` |
| `/rtp` (`/wild`) | Open the random teleport GUI (Overworld / Nether / The End) | `sealcore.teleport.rtp` (`sealcore.teleport.rtp.bypass`) |
| `/tpa <player>`, `/tpahere <player>` | Send a teleport request with confirmation GUI | `sealcore.teleport.tpa`, `sealcore.teleport.tpahere` |
| `/tpaccept [player]`, `/tpcancel [player]` | Accept (GUI) or cancel a pending teleport request | `sealcore.teleport.tpaccept`, `sealcore.teleport.tpcancel` |
| `/warp [warp]` (`/<alias>`) | List warps or teleport to a warp | `sealcore.teleport.warp` |
| `/sealcore warp <set\|remove> <name> [alias]` | Create or remove server warps | `sealcore.command.warp` |
| `/sealcore version` (`/sc`) | Display plugin and server version | *(everyone)* |
| `/sealcore reload` | Reload configs, languages, hooks, and module toggles | `sealcore.command.reload` |
| `/sealcore debug` | Show hook, storage, language, and module diagnostics | `sealcore.command.debug` |
| `/sealcore module <list\|enable\|disable\|reload> [id]` | Manage modules at runtime | `sealcore.command.module` |

- `sealcore.admin` *(default: `op`)* grants all admin subcommands and bypass permissions (`sealcore.combat.bypass`, `sealcore.economy.pay.bypass`, `sealcore.teleport.rtp.bypass`, `sealcore.teleport.tpa.bypass`).
- Player economy and teleport permissions default to `true`; `sealcore.teleport.warmup.bypass` defaults to `false`.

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
       ├── economy/
       │   ├── config.yml
       │   ├── prices.yml
       │   ├── gui/
       │   └── shop/
       └── teleport/
           ├── config.yml
           ├── warps.yml
           └── gui/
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
