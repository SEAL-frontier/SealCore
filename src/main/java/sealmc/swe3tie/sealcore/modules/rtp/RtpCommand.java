package sealmc.swe3tie.sealcore.modules.rtp;

import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * Registers and executes the {@code /rtp} command.
 */
public final class RtpCommand {

    private final RtpModule module;

    public RtpCommand(@NotNull RtpModule module) {
        this.module = module;
    }

    public void register() {
        RtpConfig.CommandConfig cmd = this.module.rtpConfig().command();
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.openGui(ctx.getSource().getSender()));

        this.module.core().commands().register(
            this.module::isActive,
            root,
            "Open random teleport GUI",
            cmd.aliases(),
            cmd.permission()
        );
    }

    private int openGui(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.module.core().lang().send(sender, "core.players-only");
            return 0;
        }
        RtpGui.open(player, this.module);
        return 1;
    }
}
