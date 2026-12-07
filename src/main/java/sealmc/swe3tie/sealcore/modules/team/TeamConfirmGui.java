package sealmc.swe3tie.sealcore.modules.team;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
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
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.lang.LangService;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.ConfirmConfig;

import java.util.List;
import java.util.UUID;

/**
 * 3-row confirmation GUI for leaving a team, disbanding a team, or kicking a member.
 * <p>
 * Closing with ESC returns to the previous GUI when opened from {@link TeamGui} or {@link TeamEditMemberGui}.
 */
public final class TeamConfirmGui implements Listener {

    public enum Mode {
        LEAVE,
        DISBAND,
        KICK
    }

    public static final class Holder implements InventoryHolder {
        private final Player viewer;
        private final Mode mode;
        private final String teamId;
        @Nullable
        private final UUID targetId;
        @Nullable
        private final String targetName;
        private final boolean returnToPreviousGui;
        private final ConfirmConfig config;
        private Inventory inventory;
        private boolean returnOnClose = true;

        public Holder(
            @NotNull Player viewer,
            @NotNull Mode mode,
            @NotNull String teamId,
            @Nullable UUID targetId,
            @Nullable String targetName,
            boolean returnToPreviousGui,
            @NotNull ConfirmConfig config
        ) {
            this.viewer = viewer;
            this.mode = mode;
            this.teamId = teamId;
            this.targetId = targetId;
            this.targetName = targetName;
            this.returnToPreviousGui = returnToPreviousGui;
            this.config = config;
        }

        public void suppressCloseReturn() {
            this.returnOnClose = false;
        }

        public boolean shouldReturnOnClose() {
            return this.returnOnClose && this.returnToPreviousGui;
        }

        @Override
        public @NotNull Inventory getInventory() {
            if (this.inventory == null) {
                throw new IllegalStateException("TeamConfirmGui inventory not initialized");
            }
            return this.inventory;
        }

        public void setInventory(@NotNull Inventory inventory) {
            this.inventory = inventory;
        }
    }

    private final TeamModule module;

    public TeamConfirmGui(@NotNull TeamModule module) {
        this.module = module;
    }

    public static void openLeave(@NotNull Player player, boolean fromGui, @NotNull TeamModule module) {
        if (!module.isActive() || !player.isOnline()) return;
        TeamRecord team = module.service().requireTeam(player);
        if (team == null) return;
        if (team.isOwner(player.getUniqueId())) {
            module.service().sendError(player, "team.owner-must-disband");
            return;
        }
        openInternal(player, Mode.LEAVE, team.id(), team.name(), null, null, fromGui, module);
    }

    public static void openDisband(@NotNull Player owner, boolean fromGui, @NotNull TeamModule module) {
        if (!module.isActive() || !owner.isOnline()) return;
        TeamRecord team = module.service().requireTeam(owner);
        if (team == null) return;
        if (!team.isOwner(owner.getUniqueId())) {
            module.service().sendError(owner, "team.no-permission");
            return;
        }
        openInternal(owner, Mode.DISBAND, team.id(), team.name(), null, null, fromGui, module);
    }

    public static void openKick(
        @NotNull Player actor,
        @NotNull String teamId,
        @NotNull UUID targetId,
        @NotNull String targetName,
        boolean fromGui,
        @NotNull TeamModule module
    ) {
        if (!module.isActive() || !actor.isOnline()) return;
        TeamRecord team = module.store().teamById(teamId);
        if (team == null) return;
        openInternal(actor, Mode.KICK, team.id(), team.name(), targetId, targetName, fromGui, module);
    }

    private static void openInternal(
        @NotNull Player viewer,
        @NotNull Mode mode,
        @NotNull String teamId,
        @NotNull String teamName,
        @Nullable UUID targetId,
        @Nullable String targetName,
        boolean fromGui,
        @NotNull TeamModule module
    ) {
        ConfirmConfig cfg = module.guiConfig().confirm();
        LangService lang = module.core().lang();
        String safeTargetName = targetName != null ? targetName : "";
        TagResolver resolvers = TagResolver.resolver(
            Placeholder.unparsed("team", teamName),
            Placeholder.unparsed("player", safeTargetName)
        );

        String titleRaw = switch (mode) {
            case LEAVE -> cfg.leaveTitle();
            case DISBAND -> cfg.disbandTitle();
            case KICK -> cfg.kickTitle();
        };
        Component title = lang.parse(TeamGuiConfig.replaceAccent(titleRaw), viewer, resolvers);

        Holder holder = new Holder(viewer, mode, teamId, targetId, safeTargetName, fromGui, cfg);
        Inventory inv = Bukkit.createInventory(holder, cfg.size(), title);
        holder.setInventory(inv);

        inv.setItem(cfg.cancel().slot(), cfg.cancel().createItem(viewer, lang, resolvers));

        switch (mode) {
            case LEAVE -> inv.setItem(cfg.leaveInfo().slot(), cfg.leaveInfo().createItem(viewer, lang, resolvers));
            case DISBAND -> inv.setItem(cfg.disbandInfo().slot(), cfg.disbandInfo().createItem(viewer, lang, resolvers));
            case KICK -> {
                if (targetId != null) {
                    inv.setItem(cfg.kickInfo().slot(), TeamGuiConfig.createPlayerHead(
                        viewer,
                        targetId,
                        safeTargetName,
                        lang,
                        cfg.kickInfo().name(),
                        cfg.kickInfo().lore(),
                        resolvers
                    ));
                } else {
                    inv.setItem(cfg.kickInfo().slot(), cfg.kickInfo().createItem(viewer, lang, resolvers));
                }
            }
        }

        List<String> confirmLore = switch (mode) {
            case LEAVE -> cfg.confirm().leaveLore();
            case DISBAND -> cfg.confirm().disbandLore();
            case KICK -> cfg.confirm().kickLore();
        };
        inv.setItem(cfg.confirm().slot(), TeamGuiConfig.createItemWithLore(
            viewer,
            lang,
            cfg.confirm().material(),
            cfg.confirm().name(),
            confirmLore,
            resolvers
        ));

        viewer.openInventory(inv);
    }

    public static void closeAll(@NotNull SealCore core) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            Runnable close = () -> {
                if (player.getOpenInventory().getTopInventory().getHolder() instanceof Holder holder) {
                    holder.suppressCloseReturn();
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
            holder.suppressCloseReturn();
            event.getWhoClicked().closeInventory();
            return;
        }
        if (event.getClickedInventory() != top) return;
        if (!(event.getWhoClicked() instanceof Player player)) return;

        int rawSlot = event.getRawSlot();
        ConfirmConfig cfg = holder.config;

        if (rawSlot == cfg.cancel().slot()) {
            holder.suppressCloseReturn();
            player.playSound(player.getLocation(), Sound.UI_BUTTON_CLICK, 0.8f, 1.0f);
            this.reopenPrevious(player, holder);
            return;
        }

        if (rawSlot == cfg.confirm().slot()) {
            holder.suppressCloseReturn();
            switch (holder.mode) {
                case LEAVE -> {
                    this.module.service().leaveTeam(player);
                    player.closeInventory();
                }
                case DISBAND -> {
                    this.module.service().disbandTeam(player);
                    player.closeInventory();
                }
                case KICK -> {
                    if (holder.targetId != null) {
                        this.module.service().kickMember(player, holder.targetId);
                    }
                    if (holder.returnToPreviousGui && this.module.store().teamOf(player.getUniqueId()) != null) {
                        TeamGui.open(player, this.module);
                    } else {
                        player.closeInventory();
                    }
                }
            }
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onInventoryClose(@NotNull InventoryCloseEvent event) {
        if (!(event.getInventory().getHolder() instanceof Holder holder)) return;
        if (!holder.shouldReturnOnClose() || !this.module.isActive()) return;

        InventoryCloseEvent.Reason reason = event.getReason();
        if (reason != InventoryCloseEvent.Reason.PLAYER && reason != InventoryCloseEvent.Reason.UNKNOWN) {
            return;
        }
        if (!(event.getPlayer() instanceof Player player) || !player.isOnline()) return;

        this.module.core().scheduler().entity(player, () -> {
            if (this.module.isActive() && player.isOnline()) {
                this.reopenPrevious(player, holder);
            }
        });
    }

    private void reopenPrevious(@NotNull Player player, @NotNull Holder holder) {
        if (!holder.returnToPreviousGui || this.module.store().teamOf(player.getUniqueId()) == null) {
            player.closeInventory();
            return;
        }
        if (holder.mode == Mode.KICK && holder.targetId != null) {
            TeamEditMemberGui.open(player, holder.teamId, holder.targetId, this.module);
        } else {
            TeamGui.open(player, this.module);
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onInventoryDrag(@NotNull InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof Holder) {
            event.setCancelled(true);
        }
    }
}
