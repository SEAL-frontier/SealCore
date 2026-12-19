package sealmc.swe3tie.sealcore.modules.misc;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.SealCore;

/**
 * Registers Brigadier commands {@code /discord}, {@code /huongdan} ({@code /guide}), and {@code /rank}.
 */
public final class MiscCommand {

    private final MiscModule module;

    public MiscCommand(@NotNull MiscModule module) {
        this.module = module;
    }

    public void register() {
        MiscConfig cfg = this.module.miscConfig();
        SealCore core = this.module.core();

        // /discord (player + console)
        MiscConfig.CommandSpec discordCmd = cfg.discordCommand();
        LiteralArgumentBuilder<CommandSourceStack> discordRoot = Commands.literal(discordCmd.name())
            .executes(ctx -> this.executeDiscord(ctx.getSource().getSender()));
        core.commands().register(
            this.module::isActive,
            discordRoot,
            "Show the server Discord invite link",
            discordCmd.aliases(),
            discordCmd.permission()
        );

        // /huongdan (/guide) (player only)
        MiscConfig.CommandSpec guideCmd = cfg.guideCommand();
        LiteralArgumentBuilder<CommandSourceStack> guideRoot = Commands.literal(guideCmd.name())
            .executes(ctx -> this.executeGuide(ctx.getSource().getSender()));
        core.commands().register(
            this.module::isActive,
            guideRoot,
            "Open the server guide GUI",
            guideCmd.aliases(),
            guideCmd.permission()
        );

        // /rank (player only)
        MiscConfig.CommandSpec rankCmd = cfg.rankCommand();
        LiteralArgumentBuilder<CommandSourceStack> rankRoot = Commands.literal(rankCmd.name())
            .executes(ctx -> this.executeRank(ctx.getSource().getSender()));
        core.commands().register(
            this.module::isActive,
            rankRoot,
            "Open the rank purchase GUI",
            rankCmd.aliases(),
            rankCmd.permission()
        );
    }

    private int executeDiscord(@NotNull CommandSender sender) {
        String url = this.module.miscConfig().discord().url();
        String shortUrl = stripProtocol(url);
        boolean validHttp = url.startsWith("https://") || url.startsWith("http://");
        if (validHttp) {
            this.module.core().lang().send(
                sender,
                "misc.discord.invite",
                Placeholder.styling("discord_link", ClickEvent.openUrl(url)),
                Placeholder.unparsed("url", shortUrl)
            );
        } else {
            this.module.core().lang().send(
                sender,
                "misc.discord.invite",
                Placeholder.styling("discord_link"),
                Placeholder.unparsed("url", shortUrl)
            );
        }
        return 1;
    }

    @NotNull
    private static String stripProtocol(@NotNull String url) {
        if (url.startsWith("https://")) return url.substring("https://".length());
        if (url.startsWith("http://")) return url.substring("http://".length());
        return url;
    }

    private int executeGuide(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        GuideGui.open(player, this.module);
        return 1;
    }

    private int executeRank(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        RankGui.open(player, this.module);
        return 1;
    }
}
