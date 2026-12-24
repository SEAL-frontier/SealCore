package sealmc.swe3tie.sealcore.modules.spawner;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;
import sealmc.swe3tie.sealcore.modules.economy.EconomyModule;
import sealmc.swe3tie.sealcore.modules.economy.ItemPriceService;
import sealmc.swe3tie.sealcore.modules.economy.SellCategory;
import sealmc.swe3tie.sealcore.modules.economy.SellHistoryStore;
import sealmc.swe3tie.sealcore.modules.economy.SellProgress;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;
import sealmc.swe3tie.sealcore.modules.stats.StatsModule;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * Core gameplay logic for SealCore spawners: Folia-safe production ticking, page sell-all via
 * {@link EconomyModule}, and natural drop-all from the player.
 */
public final class SpawnerService {

    private final SpawnerModule module;
    private final SealCore core;

    public SpawnerService(@NotNull SpawnerModule module) {
        this.module = module;
        this.core = module.core();
    }

    /** Runs one production cycle for all spawners in loaded chunks that have a nearby player. */
    public void tickProduction() {
        if (!this.module.isActive()) return;
        SpawnerConfig cfg = this.module.spawnerConfig();
        double radiusSq = (double) cfg.activationRadius() * (double) cfg.activationRadius();
        int itemsPerSpawner = cfg.itemsPerCycle();
        int pagesPerSpawner = cfg.pagesPerSpawner();

        Map<UUID, Map<Long, List<SpawnerPos>>> snapshot = this.module.store().snapshotByWorldChunk();
        for (Map.Entry<UUID, Map<Long, List<SpawnerPos>>> worldEntry : snapshot.entrySet()) {
            World world = Bukkit.getWorld(worldEntry.getKey());
            if (world == null) continue;
            for (Map.Entry<Long, List<SpawnerPos>> chunkEntry : worldEntry.getValue().entrySet()) {
                List<SpawnerPos> positions = chunkEntry.getValue();
                if (positions.isEmpty()) continue;
                SpawnerPos sample = positions.getFirst();
                int chunkX = sample.chunkX();
                int chunkZ = sample.chunkZ();
                if (!world.isChunkLoaded(chunkX, chunkZ)) continue;

                Location regionAnchor = new Location(world, (chunkX << 4) + 8, sample.y(), (chunkZ << 4) + 8);
                this.core.scheduler().at(regionAnchor, () -> {
                    if (!this.module.isActive() || !world.isChunkLoaded(chunkX, chunkZ)) return;
                    for (SpawnerPos pos : positions) {
                        SpawnerData data = this.module.store().get(pos);
                        if (data == null) continue;
                        Block block = world.getBlockAt(pos.x(), pos.y(), pos.z());
                        if (block.getType() != Material.SPAWNER) {
                            this.module.store().removeAndDelete(pos);
                            SpawnerGui.closeAllFor(this.module, pos);
                            continue;
                        }
                        if (!hasNearbyPlayer(world, pos, radiusSq)) continue;

                        long produced = (long) data.stackCount() * (long) itemsPerSpawner;
                        int toAdd = (int) Math.min(Integer.MAX_VALUE, produced);
                        int added = data.addProducedItems(toAdd, pagesPerSpawner);
                        if (added > 0) {
                            SpawnerGui.refreshViewers(this.module, pos);
                        }
                    }
                    this.module.store().saveAllDirtyAsync();
                });
            }
        }
    }

    private static boolean hasNearbyPlayer(@NotNull World world, @NotNull SpawnerPos pos, double radiusSq) {
        double cx = pos.x() + 0.5D;
        double cy = pos.y() + 0.5D;
        double cz = pos.z() + 0.5D;
        for (Player player : world.getPlayers()) {
            if (!player.isOnline() || player.isDead() || player.getGameMode() == GameMode.SPECTATOR) continue;
            Location loc = player.getLocation();
            double dx = loc.getX() - cx;
            double dy = loc.getY() - cy;
            double dz = loc.getZ() - cz;
            if ((dx * dx + dy * dy + dz * dz) <= radiusSq) {
                return true;
            }
        }
        return false;
    }

    /** Estimates the sell value of all items on {@code pageIndex} using the viewer's cached /sell multiplier. */
    public double estimatePageSellValue(@NotNull Player viewer, @NotNull SpawnerData data, int pageIndex) {
        int count = data.pageItemCount(pageIndex);
        if (count <= 0) return 0D;
        EconomyModule economy = this.findActiveEconomy();
        if (economy == null) return 0D;

        ItemPriceService prices = economy.priceService();
        ItemStack sample = new ItemStack(data.type().dropMaterial(), 1);
        double unitBase = prices.getItemPrice(sample);
        SellCategory category = prices.category(sample);
        if (category == null || !Double.isFinite(unitBase) || unitBase <= 0D) return 0D;

        Map<SellCategory, Double> progress = economy.progressStore() != null
            ? economy.progressStore().cached(viewer.getUniqueId())
            : null;
        double mult = progress != null ? SellProgress.multiplier(progress.getOrDefault(category, 0D)) : 1.0D;
        double total = unitBase * count * mult;
        return Double.isFinite(total) && total > 0D ? total : 0D;
    }

    /** Sells every item on {@code pageIndex} through the economy {@code /sell} pipeline. */
    public void sellCurrentPage(@NotNull Player player, @NotNull SpawnerData data, int pageIndex) {
        EconomyModule economy = this.findActiveEconomy();
        if (economy == null || economy.currency() == null || economy.progressStore() == null) {
            this.core.lang().send(player, "spawner.sell-unavailable");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }
        CurrencyService currency = economy.currency();
        if (!currency.supportsOnlineDeposit("money")) {
            this.core.lang().send(player, "spawner.sell-unavailable");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        ItemPriceService prices = economy.priceService();
        ItemStack sample = new ItemStack(data.type().dropMaterial(), 1);
        double unitBase = prices.getItemPrice(sample);
        SellCategory category = prices.category(sample);
        if (category == null || !Double.isFinite(unitBase) || unitBase <= 0D) {
            this.core.lang().send(player, "spawner.sell-unavailable");
            player.playSound(player.getLocation(), Sound.ENTITY_VILLAGER_NO, 0.8f, 1.0f);
            return;
        }

        UUID playerId = player.getUniqueId();
        var progressStore = economy.progressStore();
        Map<SellCategory, Double> cachedProgress = progressStore.cached(playerId);
        if (cachedProgress != null) {
            this.executeSellPage(player, data, pageIndex, economy, currency, unitBase, category, cachedProgress);
            return;
        }

        progressStore.load(playerId).whenComplete((progress, err) -> {
            this.core.scheduler().entity(player, () -> {
                if (!this.module.isActive() || !player.isOnline()) return;
                if (err != null || progress == null || !economy.isActive()) {
                    this.core.lang().send(player, "spawner.sell-failed");
                    return;
                }
                this.executeSellPage(player, data, pageIndex, economy, currency, unitBase, category, progress);
            });
        });
    }

    private void executeSellPage(
        @NotNull Player player,
        @NotNull SpawnerData data,
        int pageIndex,
        @NotNull EconomyModule economy,
        @NotNull CurrencyService currency,
        double unitBase,
        @NotNull SellCategory category,
        @NotNull Map<SellCategory, Double> progress
    ) {
        if (this.module.store().get(data.pos()) != data) return;
        int[] removed = data.clearPage(pageIndex);
        int amount = sum(removed);
        if (amount <= 0) return;

        double mult = SellProgress.multiplier(progress.getOrDefault(category, 0D));
        double total = unitBase * amount * mult;
        if (!Double.isFinite(total) || total <= 0D) {
            data.restorePage(pageIndex, removed);
            this.core.lang().send(player, "spawner.sell-failed");
            return;
        }

        if (!currency.depositOnline(player, "money", total, "spawner-sell:" + data.type().id())) {
            data.restorePage(pageIndex, removed);
            this.core.lang().send(player, "spawner.sell-failed");
            return;
        }

        this.module.store().saveAsync(data);
        UUID playerId = player.getUniqueId();
        long now = System.currentTimeMillis();
        try {
            economy.progressStore().add(playerId, category, total).whenComplete((v, err) -> {
                if (err != null) {
                    this.core.getLogger().log(Level.WARNING, "Failed to update sell progress for spawner sale by " + playerId, err);
                }
            });
            if (economy.sellHistoryStore() != null) {
                economy.sellHistoryStore().record(playerId, List.of(
                    new SellHistoryStore.RecordItem(data.type().dropMaterial(), null, null, category, amount, total, now)
                )).whenComplete((v, err) -> {
                    if (err != null) {
                        this.core.getLogger().log(Level.WARNING, "Failed to record sell history for spawner sale by " + playerId, err);
                    }
                });
            }
            StatsModule.recordSold(this.core, playerId, player.getName(), total);
        } catch (RuntimeException ex) {
            this.core.getLogger().log(Level.WARNING, "Post-credit bookkeeping failed for spawner sale by " + playerId, ex);
        }

        String standard = MoneyFormat.formatStandard(total);
        String compact = MoneyFormat.formatCompact(total);
        this.core.lang().send(player, "spawner.sold",
            Placeholder.unparsed("amount", MoneyFormat.formatStandard(amount)),
            Placeholder.unparsed("item", this.module.spawnerConfig().dropLabel(data.type())),
            Placeholder.unparsed("money", standard),
            Placeholder.unparsed("money_formatted", compact));
        player.playSound(player.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.7f, 1.25f);
        SpawnerGui.refreshViewers(this.module, data.pos());
    }

    /** Drops all items on {@code pageIndex} as if the player dropped them (Q), keeping the page blank. */
    public void dropCurrentPage(@NotNull Player player, @NotNull SpawnerData data, int pageIndex) {
        if (this.module.store().get(data.pos()) != data) return;
        int[] removed = data.clearPage(pageIndex);
        int totalDropped = sum(removed);
        if (totalDropped <= 0) return;

        this.module.store().saveAsync(data);
        World world = player.getWorld();
        Location eye = player.getEyeLocation();
        Vector baseDir = eye.getDirection().normalize();
        Material dropMat = data.type().dropMaterial();

        for (int amt : removed) {
            if (amt <= 0) continue;
            ItemStack stack = new ItemStack(dropMat, amt);
            Item entity = world.dropItem(eye, stack);
            entity.setVelocity(baseDir.clone().multiply(0.32D).add(new Vector(0D, 0.08D, 0D)));
            entity.setPickupDelay(40);
            entity.setThrower(player.getUniqueId());
        }

        player.playSound(player.getLocation(), Sound.ENTITY_ITEM_PICKUP, 0.7f, 0.85f);
        SpawnerGui.refreshViewers(this.module, data.pos());
    }

    @Nullable
    public EconomyModule findActiveEconomy() {
        if (this.core.modules().find("economy") instanceof EconomyModule economy && economy.isActive()) {
            return economy;
        }
        return null;
    }

    private static int sum(@NotNull int[] slots) {
        int total = 0;
        for (int amt : slots) total += amt;
        return total;
    }
}
