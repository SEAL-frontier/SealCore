package sealmc.swe3tie.sealcore.modules.discord;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;
import sealmc.swe3tie.sealcore.core.command.CommandUsage;
import sealmc.swe3tie.sealcore.core.hook.economy.CurrencyService;

import java.util.UUID;
import java.util.logging.Level;

/**
 * Registers {@code /link} (with {@code status} and admin {@code confirm <code> <discord_id> [tag]})
 * and {@code /unlink} (with optional admin {@code <player>}).
 */
public final class DiscordCommand {

    private static final String ADMIN_PERM = "sealcore.discord.admin";

    private final DiscordModule module;

    public DiscordCommand(@NotNull DiscordModule module) {
        this.module = module;
    }

    private static boolean isAdmin(@NotNull CommandSender sender) {
        return sender.isOp() || sender.hasPermission("sealcore.admin") || sender.hasPermission(ADMIN_PERM);
    }

    public void register() {
        DiscordConfig cfg = this.module.discordConfig();
        SealCore core = this.module.core();

        DiscordConfig.CommandSpec linkSpec = cfg.linkCommand();
        LiteralArgumentBuilder<CommandSourceStack> linkRoot = Commands.literal(linkSpec.name())
            .executes(ctx -> this.executeLink(ctx.getSource().getSender()))
            .then(Commands.literal("status")
                .executes(ctx -> this.executeStatus(ctx.getSource().getSender())))
            .then(Commands.literal("confirm")
                .requires(source -> isAdmin(source.getSender()))
                .executes(ctx -> {
                    CommandUsage.send(core.lang(), ctx.getSource().getSender(), "/link confirm <code> <discord_id> [discord_tag]");
                    return 0;
                })
                .then(Commands.argument("code", StringArgumentType.word())
                    .then(Commands.argument("discord_id", StringArgumentType.word())
                        .executes(ctx -> this.executeConfirm(
                            ctx.getSource().getSender(),
                            StringArgumentType.getString(ctx, "code"),
                            StringArgumentType.getString(ctx, "discord_id"),
                            StringArgumentType.getString(ctx, "discord_id")
                        ))
                        .then(Commands.argument("discord_tag", StringArgumentType.greedyString())
                            .executes(ctx -> this.executeConfirm(
                                ctx.getSource().getSender(),
                                StringArgumentType.getString(ctx, "code"),
                                StringArgumentType.getString(ctx, "discord_id"),
                                StringArgumentType.getString(ctx, "discord_tag")
                            ))))));

        core.commands().register(
            this.module::isActive,
            linkRoot,
            "Link your Minecraft account with Discord",
            linkSpec.aliases(),
            linkSpec.permission()
        );

        DiscordConfig.CommandSpec unlinkSpec = cfg.unlinkCommand();
        LiteralArgumentBuilder<CommandSourceStack> unlinkRoot = Commands.literal(unlinkSpec.name())
            .executes(ctx -> this.executeUnlinkSelf(ctx.getSource().getSender()))
            .then(Commands.argument("player", StringArgumentType.word())
                .requires(source -> isAdmin(source.getSender()))
                .executes(ctx -> this.executeUnlinkOther(
                    ctx.getSource().getSender(),
                    StringArgumentType.getString(ctx, "player")
                )));

        core.commands().register(
            this.module::isActive,
            unlinkRoot,
            "Unlink your Minecraft account from Discord",
            unlinkSpec.aliases(),
            unlinkSpec.permission()
        );
    }

    private int executeLink(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        DiscordLinkStore.LinkRecord existing = this.module.store().findByUuid(player.getUniqueId());
        if (existing != null) {
            this.module.core().lang().send(
                player,
                "discord.already-linked",
                Placeholder.unparsed("discord_tag", existing.discordTag()),
                Placeholder.unparsed("discord_id", existing.discordId())
            );
            return 1;
        }

        DiscordConfig cfg = this.module.discordConfig();
        DiscordLinkService.PendingCode pending = this.module.linkService().issueCode(
            player.getUniqueId(),
            player.getName(),
            cfg.codeLength(),
            cfg.codeExpireSeconds(),
            System.currentTimeMillis()
        );
        this.module.core().lang().send(
            player,
            "discord.code-issued",
            Placeholder.unparsed("code", pending.code()),
            Placeholder.unparsed("seconds", Long.toString(cfg.codeExpireSeconds()))
        );
        return 1;
    }

    private int executeStatus(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        DiscordLinkStore.LinkRecord existing = this.module.store().findByUuid(player.getUniqueId());
        if (existing == null) {
            this.module.core().lang().send(player, "discord.not-linked");
        } else {
            this.module.core().lang().send(
                player,
                "discord.status-linked",
                Placeholder.unparsed("discord_tag", existing.discordTag()),
                Placeholder.unparsed("discord_id", existing.discordId())
            );
        }
        return 1;
    }

    private int executeConfirm(@NotNull CommandSender sender, @NotNull String code,
                               @NotNull String discordId, @NotNull String discordTag) {
        String cleanDiscordId = discordId.trim();
        String cleanTag = discordTag.trim().isEmpty() ? cleanDiscordId : discordTag.trim();
        long now = System.currentTimeMillis();

        DiscordLinkService.PendingCode pending = this.module.linkService().consumeCode(code, now);
        if (pending == null) {
            this.module.core().lang().send(sender, "discord.invalid-code");
            return 0;
        }

        DiscordLinkStore.LinkRecord takenByOther = this.module.store().findByDiscordId(cleanDiscordId);
        if (takenByOther != null && !takenByOther.playerUuid().equals(pending.playerUuid())) {
            this.module.linkService().restoreCode(pending, now);
            this.module.core().lang().send(sender, "discord.discord-already-used",
                Placeholder.unparsed("player", takenByOther.playerName()));
            return 0;
        }

        DiscordLinkStore.LinkRecord record = new DiscordLinkStore.LinkRecord(
            pending.playerUuid(),
            pending.playerName(),
            cleanDiscordId,
            cleanTag,
            now
        );
        this.module.store().saveLink(record).whenComplete((v, err) -> {
            if (err != null) {
                this.module.core().getLogger().log(Level.WARNING, "Failed to save Discord link for " + pending.playerUuid(), err);
                this.reply(sender, "discord.save-failed");
                return;
            }
            this.reply(sender, "discord.confirm-success",
                Placeholder.unparsed("player", record.playerName()),
                Placeholder.unparsed("discord_tag", record.discordTag()),
                Placeholder.unparsed("discord_id", record.discordId()));

            Player online = Bukkit.getPlayer(record.playerUuid());
            if (online != null && online.isOnline()) {
                this.module.core().scheduler().entity(online, () -> {
                    if (!online.isOnline()) return;
                    this.module.core().lang().send(online, "discord.linked",
                        Placeholder.unparsed("discord_tag", record.discordTag()),
                        Placeholder.unparsed("discord_id", record.discordId()));
                });
            }

            this.grantRewardIfEligible(record.playerUuid());
        });
        return 1;
    }

    private void grantRewardIfEligible(@NotNull UUID playerUuid) {
        DiscordConfig.RewardConfig reward = this.module.discordConfig().reward();
        if (!reward.enabled() || !(reward.amount() > 0D)) return;
        if (reward.onceOnly() && this.module.store().hasReceivedReward(playerUuid)) return;

        CurrencyService currency = this.module.core().hooks().currency();
        if (currency == null || !currency.exists(reward.currency())) return;

        this.module.store().markRewarded(playerUuid, System.currentTimeMillis()).whenComplete((v, err) -> {
            if (err != null) {
                this.module.core().getLogger().log(Level.WARNING, "Failed to record Discord link reward for " + playerUuid, err);
                return;
            }
            currency.deposit(playerUuid, reward.currency(), reward.amount(), "discord:link").whenComplete((ok, depErr) -> {
                if (depErr != null || !Boolean.TRUE.equals(ok)) {
                    this.module.core().getLogger().log(Level.WARNING, "Failed to grant Discord link reward to " + playerUuid, depErr);
                    return;
                }
                Player online = Bukkit.getPlayer(playerUuid);
                if (online != null && online.isOnline()) {
                    this.module.core().scheduler().entity(online, () -> {
                        if (!online.isOnline()) return;
                        this.module.core().lang().send(online, "discord.reward-granted",
                            Placeholder.unparsed("amount", currency.format(reward.currency(), reward.amount())));
                    });
                }
            });
        });
    }

    private int executeUnlinkSelf(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        return this.unlinkUuid(sender, player.getUniqueId(), player.getName());
    }

    private int executeUnlinkOther(@NotNull CommandSender sender, @NotNull String targetName) {
        var offline = Bukkit.getOfflinePlayerIfCached(targetName);
        if (offline == null) {
            this.module.core().lang().send(sender, "core.player-not-found", Placeholder.unparsed("player", targetName));
            return 0;
        }
        return this.unlinkUuid(sender, offline.getUniqueId(), offline.getName() != null ? offline.getName() : targetName);
    }

    private int unlinkUuid(@NotNull CommandSender sender, @NotNull UUID targetUuid, @NotNull String targetName) {
        DiscordLinkStore.LinkRecord existing = this.module.store().findByUuid(targetUuid);
        if (existing == null) {
            this.module.core().lang().send(sender, "discord.not-linked");
            return 0;
        }
        this.module.store().deleteLink(targetUuid).whenComplete((v, err) -> {
            if (err != null) {
                this.module.core().getLogger().log(Level.WARNING, "Failed to unlink Discord for " + targetUuid, err);
                this.reply(sender, "discord.save-failed");
                return;
            }
            this.reply(sender, "discord.unlinked", Placeholder.unparsed("player", targetName));
        });
        return 1;
    }

    private void reply(@NotNull CommandSender sender, @NotNull String key,
                       @NotNull net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... resolvers) {
        Runnable task = () -> this.module.core().lang().send(sender, key, resolvers);
        if (sender instanceof Player player) {
            this.module.core().scheduler().entity(player, task);
        } else {
            this.module.core().scheduler().global(task);
        }
    }
}
