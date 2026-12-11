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
- **🧭 Teleport (`teleport`)** — `/tpa` / `/tpahere` / `/tpaccept` / `/tpcancel` confirmation GUIs and `/warp` (`/sealcore warp`, custom aliases, bypass worlds) on the core 5s warmup.
- **🎲 Random Teleport (`rtp`)** — 3-row `/rtp` dimension selector (Overworld / Nether / The End) with live world-border checks, safe Nether/End placement, background spot caching, and core warmup.
- **🏠 Home (`home`)** — SQL-backed `/home` 6-row GUI (10 rank-limited slots, click-to-set/teleport/delete confirm), virtual sign/chat rename, `/sethome`, `/delhome`, and Team Home hook.
- **👥 Team (`team`)** — SQL-backed player teams with 6-row `/team` GUI (search, sort, pagination, Team Home, PvP toggle), Edit Player permissions, confirm GUIs, and `/home` integration.
- **🏷️ Auction (`auction`)** — SQL-backed `/ah` 6-row marketplace (sort, category filter, virtual-sign/chat search, Buy Confirm GUI), `/ah sell`, Hopper staging GUI, `"ᴋʜᴏ đồ"` manager, and transaction history.
- **⚙️ Core Engine** — Paper & Folia native scheduling, shared teleport warmup & virtual sign service, runtime module/submodule toggles (`/sealcore reload`), auto-merging YAML configs, `en.yml`/`vi.yml` MiniMessage localization, and `PluginLoader` library resolution.

---

## 🗺️ Roadmap

- [x] **economy** — `/sell`, `/sell multiplier`, `/sell history`, `/shop`, `/worth`, packet worth lore, `/balance`, `/pay`
- [x] **combat** — PvP combat tagging, command blocking, combat-log punishment, fake lightning, kill rewards
- [x] **teleport** — `/tpa`, `/tpahere`, `/tpaccept`, `/tpcancel`, `/warp` (`/sealcore warp` & custom aliases)
- [x] **rtp** — `/rtp` dimension GUI, live border & safety checks, background spot cache
- [x] **home** — Rank-based `/home` GUI, `/sethome`, `/delhome`, virtual sign/chat rename, SQL persistence
- [ ] **shards** — AFK shard rewards & custom Amethyst gear
- [x] **auction** — Player-to-player auction house (`/ah`, `/ah sell`, Confirm Buy, Your Items, Hopper sell GUI, Transaction History)
- [ ] **bounty** — Player bounty hunting system
- [ ] **duel** — 1v1 PvP arenas with optional item stakes
- [ ] **stats** — Survival statistics & leaderboards
- [ ] **spawner** — Virtual spawners for lag-free grinding
- [x] **team** — Player teams with 6-row management GUI, per-member permissions, PvP toggle, and Team Home

---

## 🛡️ Commands & Permissions

| Command | Description | Default Permission |
| --- | --- | --- |
| `/balance [player]` (`/bal`) | Check your or another player's balance | `sealcore.economy.balance`, `sealcore.economy.balance.others` |
| `/pay <player> <amount>` | Send money (supports `10k`, `1.5m`, etc.) | `sealcore.economy.pay` (`sealcore.economy.pay.bypass`) |
| `/sell [multiplier \| history]` (`/sel`) | Open the sell GUI, multiplier progression, or history | `sealcore.economy.sell` |
| `/worth` | Open the item worth browser GUI | `sealcore.economy.worth` |
| `/shop` | Open the server shop GUI | `sealcore.economy.shop` |
| `/rtp` (`/wild`) | Open the random teleport GUI (Overworld / Nether / The End) | `sealcore.rtp` (`sealcore.rtp.bypass`) |
| `/home [name\|1-10]` (`/homes`) | Open the 6-row `/home` GUI or teleport to a home | `sealcore.home` (`sealcore.home.limit.<1-10>`) |
| `/sethome [name]` | Set a home in the next free slot or update an existing home | `sealcore.home.sethome` |
| `/delhome <name\|1-10>` | Open the delete confirmation GUI for a home | `sealcore.home.delhome` |
| `/team [create\|invite\|join\|kick\|leave\|disband\|home\|sethome\|chat]` (`/teams`, `/t`) | Open `/team` GUI or manage team membership, home, PvP, and chat toggle | `sealcore.team`, `sealcore.team.create`, `sealcore.team.size.<N>` |
| `/ah [sell <price>]` (`/auction`) | Open the `/ah` auction house GUI or list your held item | `sealcore.auction`, `sealcore.auction.sell`, `sealcore.auction.limit.<1-17>` |
| `/tpa <player>`, `/tpahere <player>` | Send a teleport request with confirmation GUI | `sealcore.teleport.tpa`, `sealcore.teleport.tpahere` |
| `/tpaccept [player]`, `/tpcancel [player]` | Accept (GUI) or cancel a pending teleport request | `sealcore.teleport.tpaccept`, `sealcore.teleport.tpcancel` |
| `/warp [warp]` (`/<alias>`) | List warps or teleport to a warp | `sealcore.teleport.warp` |
| `/sealcore warp <set\|remove> <name> [alias]` | Create or remove server warps | `sealcore.command.warp` |
| `/sealcore version` (`/sc`) | Display plugin and server version | *(everyone)* |
| `/sealcore reload` | Reload configs, languages, hooks, and module toggles | `sealcore.command.reload` |
| `/sealcore debug` | Show hook, storage, language, and module diagnostics | `sealcore.command.debug` |
| `/sealcore module <list\|enable\|disable\|reload> [id]` | Manage modules at runtime | `sealcore.command.module` |

- `sealcore.admin` *(default: `op`)* grants all admin subcommands, bypass permissions (`sealcore.combat.bypass`, `sealcore.economy.pay.bypass`, `sealcore.rtp.bypass`, `sealcore.teleport.tpa.bypass`), `sealcore.home.limit.*`, `sealcore.team.size.*`, and `sealcore.auction.limit.*`.
- Player economy, teleport, `/home`, `/team`, and `/ah` commands default to `true`; `sealcore.home.limit.<1-10>` (default `2`), `sealcore.team.size.<N>` (default `10`), `sealcore.auction.limit.<1-17>` (default `5`), and `sealcore.teleport.warmup.bypass` default to `false`.

---

## 🧩 PlaceholderAPI

When **PlaceholderAPI** is installed, SealCore registers the `%sealcore_<module>_<param>%` expansion:

- `%sealcore_economy_balance%` / `%sealcore_economy_money%` — Standard formatted balance
- `%sealcore_economy_balance_compact%` / `%sealcore_economy_balance_formatted%` — Compact formatted balance (`1.5M`)
- `%sealcore_combat_in_combat%` — `true` or `false`
- `%sealcore_combat_time_left%` — Remaining combat seconds (`0` when out of combat)
- `%sealcore_team_name%`, `%sealcore_team_role%`, `%sealcore_team_members%`, `%sealcore_team_online%`, `%sealcore_team_pvp%`, `%sealcore_team_chat%` — Team info & toggle states
- `%sealcore_auction_active%`, `%sealcore_auction_player_listed%`, `%sealcore_auction_player_expired%`, `%sealcore_auction_player_limit%` — Active market & player listing counts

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
       ├── auction/
       │   ├── config.yml
       │   └── gui/
       ├── combat/config.yml
       ├── economy/
       │   ├── config.yml
       │   ├── prices.yml
       │   ├── gui/
       │   └── shop/
       ├── home/
       │   ├── config.yml
       │   └── gui/
       ├── rtp/
       │   ├── config.yml
       │   └── gui/
       ├── team/
       │   ├── config.yml
       │   └── gui/
       └── teleport/
           ├── config.yml
           ├── warps.yml
           └── gui/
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
