package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import com.destroystokyo.paper.profile.PlayerProfile;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.ui.GuiStyle;
import sealmc.swe3tie.sealcore.core.text.SmallCaps;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Confirmation / acceptance 3-row GUI for {@code /tpa}, {@code /tpahere}, and {@code /tpaccept}.
 */
public final class TpaGui implements Listener {

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final UUID subjectId;
        private final String subjectName;
        private final TpaGuiConfig.Mode mode;
        private final TpaGuiConfig config;
        private Inventory inventory;

        public Holder(
            @NotNull Player viewer,
            @NotNull UUID subjectId,
            @NotNull String subjectName,
            @NotNull TpaGuiConfig.Mode mode,
            @NotNull TpaGuiConfig config
        ) {
            this.viewer = viewer;
            this.subjectId = subjectId;
            this.subjectName = subjectName;
            this.mode = mode;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public UUID subjectId() {
            return this.subjectId;
        }

        @NotNull
        public String subjectName() {
            return this.subjectName;
        }

        @NotNull
        public TpaGuiConfig.Mode mode() {
            return this.mode;
        }

        @NotNull
        public TpaGuiConfig config() {
            return this.config;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("TpaGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private final TpaSubmodule submodule;

    public TpaGui(@NotNull TpaSubmodule submodule) {
        this.submodule = submodule;
    }

    public static void openSend(@NotNull Player sender, @NotNull Player target, @NotNull TpaType type, @NotNull TpaSubmodule submodule) {
        TpaGuiConfig.Mode mode = type == TpaType.TPA ? TpaGuiConfig.Mode.TPA_SEND : TpaGuiConfig.Mode.TPAHERE_SEND;
        open(sender, target, mode, submodule);
    }

    public static void openAccept(@NotNull Player receiver, @NotNull Player sender, @NotNull TpaType type, @NotNull TpaSubmodule submodule) {
        TpaGuiConfig.Mode mode = type == TpaType.TPA ? TpaGuiConfig.Mode.TPA_ACCEPT : TpaGuiConfig.Mode.TPAHERE_ACCEPT;
        open(receiver, sender, mode, submodule);
    }

    private record SubjectSnapshot(
        @NotNull UUID id,
        @NotNull String name,
        @NotNull String pingDisplay,
        @NotNull PlayerProfile profile,
        @NotNull World.Environment environment
    ) {
    }

    private static void open(@NotNull Player viewer, @NotNull Player subject, @NotNull TpaGuiConfig.Mode mode, @NotNull TpaSubmodule submodule) {
        SealCore core = submodule.parent().core();
        if (core.scheduler().owns(subject)) {
            SubjectSnapshot snap = snapshotSubject(subject, core);
            dispatchOpenWithSnapshot(viewer, snap, mode, submodule);
        } else {
            core.scheduler().entity(subject, () -> {
                if (!subject.isOnline()) return;
                SubjectSnapshot snap = snapshotSubject(subject, core);
                dispatchOpenWithSnapshot(viewer, snap, mode, submodule);
            });
        }
    }

    @NotNull
    private static SubjectSnapshot snapshotSubject(@NotNull Player subject, @NotNull SealCore core) {
        String parsedPing = core.hooks().placeholders().parse(subject, "%player_ping%");
        String pingDisplay = ("%player_ping%".equals(parsedPing) || parsedPing.isBlank())
            ? subject.getPing() + "ms"
            : parsedPing;
        return new SubjectSnapshot(
            subject.getUniqueId(),
            subject.getName(),
            pingDisplay,
            subject.getPlayerProfile(),
            subject.getWorld().getEnvironment()
        );
    }

    private static void dispatchOpenWithSnapshot(
        @NotNull Player viewer,
        @NotNull SubjectSnapshot subject,
        @NotNull TpaGuiConfig.Mode mode,
        @NotNull TpaSubmodule submodule
    ) {
        SealCore core = submodule.parent().core();
        Runnable build = () -> {
            if (!viewer.isOnline() || !submodule.parent().isActive() || !submodule.isEnabled()) return;
            LangService lang = core.lang();
            TpaGuiConfig cfg = submodule.guiConfig();

            Component title = lang.parse(cfg.titleFor(mode), viewer);
            Holder holder = new Holder(viewer, subject.id(), subject.name(), mode, cfg);
            Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
            holder.setInventory(inv);

            // Slot 11: Cancel
            TpaGuiConfig.SimpleButton cancel = cfg.cancelButton();
            placeItem(inv, cancel.slot(), buildItem(cancel.material(), cancel.name(), cancel.lore(), viewer, lang, Map.of()));

            // Slot 13: Region + Ping (snapshotted on subject's owning thread)
            TpaGuiConfig.SimpleButton region = cfg.regionButton();
            List<String> regionLore = new ArrayList<>(region.lore().size());
            for (String line : region.lore()) {
                regionLore.add(line.replace("{REGION}", cfg.regionName()).replace("%player_ping%", subject.pingDisplay()));
            }
            placeItem(inv, region.slot(), buildItem(region.material(), region.name(), regionLore, viewer, lang, Map.of()));

            // Slot 14: Subject player's head
            TpaGuiConfig.HeadButton head = cfg.headButton();
            Map<String, String> headPlaceholders = Map.of(
                "PLAYER", subject.name(),
                "PLAYER_NAME_LOW_CAPS", SmallCaps.convert(subject.name())
            );
            ItemStack headItem = buildItem(Material.PLAYER_HEAD, head.name(), head.loreFor(mode), viewer, lang, headPlaceholders);
            if (headItem.getItemMeta() instanceof SkullMeta skullMeta) {
                skullMeta.setPlayerProfile(subject.profile());
                headItem.setItemMeta(skullMeta);
            }
            placeItem(inv, head.slot(), headItem);

            // Slot 15: Subject player's world
            TpaGuiConfig.WorldButton worldBtn = cfg.worldButton();
            Material worldMat = TpaGuiConfig.worldMaterial(subject.environment());
            Map<String, String> worldPlaceholders = Map.of("WORLD", cfg.worldDisplayName(subject.environment()));
            placeItem(inv, worldBtn.slot(), buildItem(worldMat, worldBtn.name(), worldBtn.lore(), viewer, lang, worldPlaceholders));

            // Slot 17: Confirm / Accept
            TpaGuiConfig.ConfirmButton confirm = cfg.confirmButton();
            Map<String, String> confirmPlaceholders = Map.of("PLAYER", subject.name());
            placeItem(inv, confirm.slot(), buildItem(
                confirm.material(),
                confirm.nameFor(mode),
                confirm.loreFor(mode),
                viewer,
                lang,
                confirmPlaceholders
            ));

            viewer.openInventory(inv);
        };
        if (core.scheduler().owns(viewer)) {
            build.run();
        } else {
            core.scheduler().entity(viewer, build);
        }
    }

    public static void closeAll(@NotNull SealCore core) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder) {
                    player.closeInventory();
                }
            };
            if (core.scheduler().owns(player)) {
                close.run();
            } else {
                core.scheduler().entity(player, close);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryClick(@NotNull InventoryClickEvent event) {
        Inventory top = event.getView().getTopInventory();
        if (!(top.getHolder() instanceof Holder holder)) return;

        event.setCancelled(true);
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        if (rawSlot != event.getSlot() || rawSlot < 0 || rawSlot >= top.getSize()) return;

        TpaGuiConfig cfg = holder.config();
        if (rawSlot == cfg.cancelButton().slot()) {
            player.closeInventory();
            if (holder.mode().isAccept()) {
                this.submodule.service().declineRequest(player, holder.subjectId());
            }
            return;
        }

        if (rawSlot == cfg.confirmButton().slot()) {
            player.closeInventory();
            switch (holder.mode()) {
                case TPA_SEND -> this.handleSendConfirm(player, holder, TpaType.TPA);
                case TPAHERE_SEND -> this.handleSendConfirm(player, holder, TpaType.TPAHERE);
                case TPA_ACCEPT, TPAHERE_ACCEPT -> this.submodule.service().acceptRequest(player, holder.subjectId());
            }
        }
    }

    private void handleSendConfirm(@NotNull Player sender, @NotNull Holder holder, @NotNull TpaType type) {
        Player target = Bukkit.getPlayer(holder.subjectId());
        if (target == null || !target.isOnline()) {
            this.submodule.parent().core().lang().send(
                sender,
                "teleport.tpa.target-offline",
                net.kyori.adventure.text.minimessage.tag.resolver.Placeholder.unparsed("player", holder.subjectName())
            );
            return;
        }
        this.submodule.service().sendRequest(sender, target, type);
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        Player player = event.getPlayer();
        this.submodule.service().onPlayerQuit(player.getUniqueId(), player.getName());
    }

    private static void placeItem(@NotNull Inventory inv, int slot, @NotNull ItemStack item) {
        if (slot >= 0 && slot < inv.getSize()) {
            inv.setItem(slot, item);
        }
    }

    @NotNull
    private static ItemStack buildItem(
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull Player papiSubject,
        @NotNull LangService lang,
        @NotNull Map<String, String> placeholders
    ) {
        ItemStack item = new ItemStack(material);
        ItemMeta meta = item.getItemMeta();
        if (meta == null) return item;

        String renderedName = applyPlaceholders(name, placeholders);
        if (!renderedName.isEmpty()) {
            meta.displayName(lang.parse(renderedName, papiSubject).decoration(TextDecoration.ITALIC, false));
        }

        if (!lore.isEmpty()) {
            List<Component> renderedLore = new ArrayList<>(lore.size());
            for (String line : lore) {
                renderedLore.add(lang.parse(applyPlaceholders(line, placeholders), papiSubject)
                    .decoration(TextDecoration.ITALIC, false));
            }
            meta.lore(renderedLore);
        }

        item.setItemMeta(meta);
        return item;
    }

    @NotNull
    private static String applyPlaceholders(@NotNull String text, @NotNull Map<String, String> placeholders) {
        String result = GuiStyle.replaceAccent(text);
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            result = result.replace("{" + entry.getKey() + "}", entry.getValue());
        }
        return result;
    }
}
