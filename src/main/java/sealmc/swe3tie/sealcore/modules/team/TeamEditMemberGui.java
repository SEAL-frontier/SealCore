package sealmc.swe3tie.sealcore.modules.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.core.text.SmallCaps;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.EditMemberConfig;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.PermissionButtonConfig;

import java.util.Map;
import java.util.UUID;

/**
 * 3-row member permission editor GUI (Slots 11–16 = 6 toggleable permissions, Slot 17 = Kick button).
 * <p>
 * Closing with ESC returns the viewer to {@link TeamGui}.
 */
public final class TeamEditMemberGui implements Listener {

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final String teamId;
        private final UUID targetId;
        private final EditMemberConfig config;
        private Inventory inventory;
        private boolean returnToMainOnClose = true;

        public Holder(
            @NotNull Player viewer,
            @NotNull String teamId,
            @NotNull UUID targetId,
            @NotNull EditMemberConfig config
        ) {
            this.viewer = viewer;
            this.teamId = teamId;
            this.targetId = targetId;
            this.config = config;
        }

        @NotNull
        public Player viewer() {
            return this.viewer;
        }

        @NotNull
        public String teamId() {
            return this.teamId;
        }

        @NotNull
        public UUID targetId() {
            return this.targetId;
        }

        @NotNull
        public EditMemberConfig config() {
            return this.config;
        }

        public void suppressCloseReopen() {
            this.returnToMainOnClose = false;
        }

        public boolean shouldReturnToMainOnClose() {
            return this.returnToMainOnClose;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("TeamEditMemberGui inventory not initialized");
            }
            return this.inventory;
        }
    }

    private final TeamModule module;

    public TeamEditMemberGui(@NotNull TeamModule module) {
        this.module = module;
    }

    public static void open(
        @NotNull Player viewer,
        @NotNull String teamId,
        @NotNull UUID targetId,
        @NotNull TeamModule module
    ) {
        if (!module.isActive() || !viewer.isOnline()) return;

        TeamRecord team = module.store().teamById(teamId);
        if (team == null) return;
        TeamMember target = team.member(targetId);
        if (target == null || team.isOwner(targetId) || targetId.equals(viewer.getUniqueId())) {
            TeamGui.open(viewer, module);
            return;
        }

        EditMemberConfig cfg = module.guiConfig().editMember();
        Component title = module.core().lang().parse(
            TeamGuiConfig.replaceAccent(cfg.title()),
            viewer,
            Placeholder.unparsed("player", target.lastKnownName()),
            Placeholder.unparsed("player_small_caps", SmallCaps.convert(target.lastKnownName()))
        );

        Holder holder = new Holder(viewer, teamId, targetId, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);
        populate(inv, viewer, target, cfg, module.core().lang());

        viewer.openInventory(inv);
    }

    private static void populate(
        @NotNull Inventory inv,
        @NotNull Player viewer,
        @NotNull TeamMember target,
        @NotNull EditMemberConfig cfg,
        @NotNull LangService lang
    ) {
        for (Map.Entry<TeamPermission, PermissionButtonConfig> entry : cfg.permissions().entrySet()) {
            TeamPermission perm = entry.getKey();
            PermissionButtonConfig btn = entry.getValue();
            boolean enabled = target.has(perm);
            Material mat = enabled ? cfg.enabledMaterial() : cfg.disabledMaterial();
            Component status = lang.parse(
                TeamGuiConfig.replaceAccent(enabled ? cfg.statusEnabled() : cfg.statusDisabled()),
                viewer
            );
            inv.setItem(btn.slot(), TeamGuiConfig.createItemWithLore(
                viewer,
                lang,
                mat,
                btn.name(),
                btn.lore(),
                Placeholder.component("status", status),
                Placeholder.unparsed("player", target.lastKnownName())
            ));
        }

        inv.setItem(cfg.kickAction().slot(), cfg.kickAction().createItem(
            viewer,
            lang,
            Placeholder.unparsed("player", target.lastKnownName())
        ));
    }

    public static void closeAll(@NotNull SealCore core) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder) {
                    holder.suppressCloseReopen();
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
        if (!this.module.isActive()) {
            holder.suppressCloseReopen();
            event.getWhoClicked().closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        TeamRecord current = this.module.store().teamOf(player.getUniqueId());
        TeamRecord team = this.module.store().teamById(holder.teamId());
        TeamMember target = team == null ? null : team.member(holder.targetId());
        if (current == null || !current.id().equals(holder.teamId())
            || team == null || target == null || team.isOwner(holder.targetId())) {
            holder.suppressCloseReopen();
            if (current != null) {
                TeamGui.open(player, this.module);
            } else {
                player.closeInventory();
            }
            return;
        }

        int rawSlot = event.getRawSlot();
        EditMemberConfig cfg = holder.config();

        for (PermissionButtonConfig btn : cfg.permissions().values()) {
            if (rawSlot == btn.slot()) {
                if (this.module.service().toggleMemberPermission(player, holder.targetId(), btn.permission())) {
                    TeamRecord updatedTeam = this.module.store().teamById(holder.teamId());
                    TeamMember updatedMember = updatedTeam == null ? null : updatedTeam.member(holder.targetId());
                    if (updatedMember != null) {
                        populate(top, player, updatedMember, cfg, this.module.core().lang());
                    }
                }
                return;
            }
        }

        if (rawSlot == cfg.kickAction().slot()) {
            if (!team.hasPermission(player.getUniqueId(), TeamPermission.KICK)) {
                this.module.service().sendError(player, "team.no-permission");
                return;
            }
            holder.suppressCloseReopen();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            TeamConfirmGui.openKick(player, team.id(), holder.targetId(), target.lastKnownName(), true, this.module);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(@NotNull InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) return;
        if (!holder.shouldReturnToMainOnClose() || !this.module.isActive()) return;

        InventoryCloseEvent.Reason reason = event.getReason();
        if (reason != InventoryCloseEvent.Reason.PLAYER && reason != InventoryCloseEvent.Reason.UNKNOWN) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player) || !player.isOnline()) return;

        this.module.core().scheduler().entity(player, () -> {
            TeamRecord current = this.module.store().teamOf(player.getUniqueId());
            if (this.module.isActive() && player.isOnline() && current != null && current.id().equals(holder.teamId())) {
                TeamGui.open(player, this.module);
            }
        });
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
