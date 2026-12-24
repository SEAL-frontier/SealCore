package sealmc.swe3tie.sealcore.modules.economy;

import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.logging.Level;

/** Delivers pending offline payment notifications when a player joins and evicts caches on quit. */
public final class EconomyJoinListener implements Listener {

    private record Notification(long id, String senderName, double amount) {
    }

    private final EconomyModule module;

    public EconomyJoinListener(@NotNull EconomyModule module) {
        this.module = module;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerQuit(@NotNull PlayerQuitEvent event) {
        this.module.evictPlayerCaches(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPlayerJoin(@NotNull PlayerJoinEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        // Warm sell progress cache in the background so economy placeholders respond immediately.
        this.module.progressStore().load(uuid).exceptionally(ex -> {
            this.module.core().getLogger().log(Level.WARNING,
                "Failed to preload sell progress for " + uuid, ex);
            return null;
        });
        String table = this.module.core().storage().table("economy_notifications");

        this.module.core().storage().query(connection -> {
            List<Notification> list = new ArrayList<>();
            String sql = "SELECT id, sender_name, amount FROM " + table + " WHERE receiver_uuid = ? ORDER BY id ASC";
            try (PreparedStatement ps = connection.prepareStatement(sql)) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new Notification(rs.getLong(1), rs.getString(2), rs.getDouble(3)));
                    }
                }
            }
            return list;
        }).thenAccept(notifications -> {
            if (notifications.isEmpty()) return;
            long maxId = notifications.getLast().id();

            // Deliver notifications on player entity scheduler after 20 ticks delay;
            // delete fetched IDs only once the player is confirmed online for delivery.
            this.module.core().scheduler().entityLater(player, () -> {
                if (!this.module.isActive() || !player.isOnline()) return;

                this.module.core().storage().execute(connection -> {
                    String delSql = "DELETE FROM " + table + " WHERE receiver_uuid = ? AND id <= ?";
                    try (PreparedStatement ps = connection.prepareStatement(delSql)) {
                        ps.setString(1, uuid.toString());
                        ps.setLong(2, maxId);
                        ps.executeUpdate();
                    }
                }).exceptionally(ex -> {
                    this.module.core().getLogger().log(Level.WARNING,
                        "Failed to delete delivered payment notifications for " + uuid, ex);
                    return null;
                });

                var lang = this.module.core().lang();
                String chatKey = lang.has("economy.pay.receiver.offline")
                    ? "economy.pay.receiver.offline"
                    : "economy.pay.receiver.chat";

                for (Notification n : notifications) {
                    String unformatted = MoneyFormat.formatStandard(n.amount());
                    String formatted = MoneyFormat.formatCompact(n.amount());
                    lang.send(player, chatKey,
                        Placeholder.unparsed("player", n.senderName()),
                        Placeholder.unparsed("amount", unformatted),
                        Placeholder.unparsed("amount_formatted", formatted),
                        Placeholder.unparsed("money", unformatted),
                        Placeholder.unparsed("money_formatted", formatted));

                    lang.sendActionBar(player, "economy.pay.receiver.actionbar",
                        Placeholder.unparsed("player", n.senderName()),
                        Placeholder.unparsed("amount", unformatted),
                        Placeholder.unparsed("amount_formatted", formatted),
                        Placeholder.unparsed("money", unformatted),
                        Placeholder.unparsed("money_formatted", formatted));
                }
            }, null, 20L);
        }).exceptionally(ex -> {
            this.module.core().getLogger().log(Level.WARNING,
                "Failed to load offline payment notifications for " + uuid, ex);
            return null;
        });
    }
}
