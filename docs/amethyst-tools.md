# Amethyst Mythic Tools

Enable `modules.shards` and give administrators `sealcore.command.mythic_tools` (op and `sealcore.admin` by default). Restart once to register the command. Subsequent settings and language edits use `/sealcore reload`.

```text
/sealcore mythic_tools give Alex amethyst_pickaxe 7d
/sealcore mythic_tools give Alex amethyst_shovel 86400
/sealcore mythic_tools give Alex amethyst_axe 6d23h59m
/sealcore mythic_tools give Alex amethyst_sell_axe 100
/sealcore mythic_tools give Alex amethyst_bucket 50
```

Bare durations are seconds. Combined d/h/m/s units ignore case. Uses range from 1 to 2,147,483,647. Grants require an online player. Overflow drops at their feet.

## Integration

Paper 1.21.11 is the compilation baseline with JDK 25 and Java 21 bytecode. Shards owns the listeners and 20-tick scan. World operations run in server events or through SealScheduler on the owning entity or region. Searches skip unloaded and unowned chunks. The integration checks also run against Folia 26.2 build 7. No MythicMobs, MythicLib, resource pack or Vault is required.

Resolve the active Shards module again after disable/enable. Use the owning server thread for item operations. Create each reward separately so every UUID and timer is fresh.

```java
if (core.modules().find("shards") instanceof ShardsModule shards && shards.isActive()) {
    MythicTools tools = shards.mythicTools();
    ItemStack reward = tools.createTool("amethyst_pickaxe", "7d");
    InventoryUtil.giveOrDrop(player, reward);
}
```

`createTool(String, String)` throws `IllegalArgumentException` for invalid input. The service also provides `isMythicTool`, `getToolId` (null for other items), `updateItemLore`, `pauseTimer` and `resumeTimer`. Timer changes return whether a transition occurred. Persist the modified item. Paused tools cannot activate. Ordinary storage never pauses time.

## Policies and limits

- Edit `modules/shards/config.yml` under `mythic-tools`. Set `consume-empty-sale: false` to waive empty sales. Denied or failed sales cost nothing. Names, lore and messages use `shards.tools` in both language files. Enchantment text uses client translations.
- The namespace remains `sealcore` with the five original PDC keys. Missing instance IDs are assigned lazily. Each stack is normalized to one item. Optional `remove-player-duplicates: true` deletes later copies in the same player inventory, keeping the first slot. This cannot detect copies across players, offline data, other inventories or time. It defaults to false.
- Scans cover player storage, open placed containers and personal ender chests. Virtual previews are skipped. Held timers are checked every second but lore refreshes on inventory events and slot changes to avoid interrupting mining. Expiry is lazy, including after restarts. Automated transfers have no player to notify.
- The timber search can fell player-built structures. It follows matching wood in 26 directions, up to 256 wood and 512 foliage. Extra blocks use player breaks. The bucket targets only WATER within 3×3×3. Fluid physics may refill it.
- Protection uses normal break events, per-water bucket and break checks, and right-click and break checks on each actual chest half. Locked, covered (occluding block) and loot-table chests are excluded. Synthetic checks can trigger third-party event listeners. Test claim plugins that use custom menus, packet checks or inventory-open-only rules before enabling sales.
- Shards can run without ExcellentEconomy. Currency rewards require their mapped currency. Sales require active Economy pricing and an online ExcellentEconomy money provider. After changing providers reload SealCore. The sell axe skips bundles, shulkers and mythic tools. Regular selling also excludes mythic tools.
- One sale per player can be pending. The progress read is asynchronous. On the player thread the action rechecks tool, proximity, chest and access, prices live stacks with category multipliers, reserves exact slots and deposits once synchronously. Busy accounts, unsupported rounding and balance limits fail closed. Failed credit restores the reserved slots. A confirmed credit commits the sale. Subsequent history or progress write failures are logged and never restore paid items. This is an in-memory transaction. A process crash or a provider that changes the balance and then cannot report the outcome cannot be resolved atomically across the two systems.

## Verification during implementation

- The offline Gradle build passed all 266 JUnit tests. The new tests cover input validation and overflow, time formatting, all six mining faces, wood and foliage matching, and sale rollback for rejection and exceptions.
- An isolated Paper 1.21.11 build 133 server with a Mineflayer client exercised grants, overflow, fresh UUIDs, duplicate removal, all five abilities, both bucket hands, last uses, durability cutoff, spawn boundaries, reload and module disable/enable. The client used a fixed dig delay because its enchantment parser rejected the server item format.
- With ExcellentEconomy 2.8.0-sealcore.2, sales of 12, 16 and 10 stone in single, double and trapped chests produced a matching $38 in balance, progress and history. Tests also covered unsellables, empty sales, a protected second half, a stale provider, disabled Economy and boot without ExcellentEconomy.
- A restart tested offline expiry. A temporary test plugin exercised pause and resume against a live inventory and confirmed that the matching virtual preview survived.
- The original Paper smoke checks did not cover third-party claims, every tree limit or a provider crash during credit. Folia, hopper transfers and both repair methods are covered by the follow-up checks described below. Use the checklist below for deployment verification.

## Manual Paper checklist

- [ ] Check console, op, delegated and unauthorized command access and suggestions. Try an offline target, invalid units, overflow and a full inventory.
- [ ] Inspect all five defaults, translated lore and UUIDs. Grant identical tools twice and verify different IDs. Try an old tool without an ID, a forced stack, duplicate removal both ways and a virtual preview with a shared ID.
- [ ] Mine and dig all six faces. Check drops, Silk Touch, nonpreferred blocks, bedrock, protected center and protected neighbors.
- [ ] Fell mixed stripped wood, diagonal branches, azalea and Nether trees. Check family boundaries, search caps, player-built wood and denied breaks.
- [ ] Test both bucket hands together and separately. Check flowing water, protected water, waterlogging, lava, no water and final use.
- [ ] Test single, trapped, double and adjacent independent chests. Deny only interaction or protect the other half. Check locks, unsellable stacks, mythic tools, empty-sale policy, last use, multiplier, balance, progress and history.
- [ ] Disable economy or remove money mapping. Force a refused deposit and verify exact slot restoration, no extra credit, no progress and no lost use.
- [ ] Reach one durability during a tree and a plane. Try mining, attacks and stripping, then repair via anvil and Mending.
- [ ] Expire in hand, on ground, in storage, via hopper, after logout and across restart. Pause through the API, wait beyond the deadline, resume and check remaining time and both feedback channels.
- [ ] Reload repeatedly, disable and re-enable shards. Verify command gating, one effect per activation, one scan and no stale pending sales.

## Folia verification

The follow-up uses Folia 26.2 build 7, Java 25, ExcellentEconomy 2.8.0-sealcore.2 and nightcore 2.16.6. The isolated server accepts a Mineflayer 1.21.11 client through ViaVersion and ViaBackwards 5.13.2. All world, inventory and repair operations execute on Folia. The client protocol translation is a test dependency.

The repeatable fixture and client are in [testing/mythic-tools](testing/mythic-tools/README.md). Anvil opening while holding an exhausted tool now allows the block interaction and denies use of the held item. This preserves the repair workflow while keeping the exhausted tool unusable.

Both automated clients completed all checks concurrently at x=0.5 and x=2048.5 against the staged build. Live tools reached the destination chest through a hopper. Expired tools were removed. Area operations stopped at 2,030 damage. Anvil repairs retained the instance UUID and reduced damage to 2, and 100 XP repaired an exhausted Mending tool to 1,830. Area mining worked after each repair. No ownership exceptions appeared in the server log. The staged commit passed 260 JUnit tests. Unrelated working-tree edits were excluded from that build.
