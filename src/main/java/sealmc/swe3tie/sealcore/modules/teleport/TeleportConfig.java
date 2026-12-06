package sealmc.swe3tie.sealcore.modules.teleport;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shared configuration snapshot for {@link TeleportModule} (warmup and interruption rules
 * used across all teleport submodules).
 */
public record TeleportConfig(
    int warmupSeconds,
    @NotNull String warmupBypassPermission,
    boolean cancelOnMove,
    boolean cancelOnDamage
) {

    public static final int DEFAULT_WARMUP_SECONDS = 5;
    public static final String DEFAULT_WARMUP_BYPASS_PERMISSION = "sealcore.teleport.warmup.bypass";

    @NotNull
    public static TeleportConfig load(@Nullable ConfigurationSection root) {
        ConfigurationSection warmup = root == null ? null : root.getConfigurationSection("warmup");
        int seconds = warmup == null
            ? DEFAULT_WARMUP_SECONDS
            : Math.max(0, warmup.getInt("seconds", DEFAULT_WARMUP_SECONDS));
        String bypassPerm = warmup == null
            ? DEFAULT_WARMUP_BYPASS_PERMISSION
            : warmup.getString("bypass-permission", DEFAULT_WARMUP_BYPASS_PERMISSION);
        if (bypassPerm == null) bypassPerm = "";
        boolean cancelOnMove = warmup == null || warmup.getBoolean("cancel-on-move", true);
        boolean cancelOnDamage = warmup == null || warmup.getBoolean("cancel-on-damage", true);

        return new TeleportConfig(seconds, bypassPerm.trim(), cancelOnMove, cancelOnDamage);
    }
}
