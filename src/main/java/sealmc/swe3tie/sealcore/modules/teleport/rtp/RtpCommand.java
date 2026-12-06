package sealmc.swe3tie.sealcore.modules.teleport.rtp;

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

    private final RtpSubmodule submodule;

    public RtpCommand(@NotNull RtpSubmodule submodule) {
        this.submodule = submodule;
    }

    public void register() {
        RtpConfig.CommandConfig cmd = this.submodule.config().command();
        LiteralArgumentBuilder<CommandSourceStack> root = Commands.literal(cmd.name())
            .executes(ctx -> this.openGui(ctx.getSource().getSender()));

        this.submodule.parent().core().commands().register(
            () -> this.submodule.parent().isActive() && this.submodule.isEnabled(),
            root,
            "Open random teleport GUI",
            cmd.aliases(),
            cmd.permission()
        );
    }

    private int openGui(@NotNull CommandSender sender) {
        if (!(sender instanceof Player player)) {
            this.submodule.parent().core().lang().send(sender, "core.players-only");
            return 0;
        }
        RtpGui.open(player, this.submodule);
        return 1;
    }
}
