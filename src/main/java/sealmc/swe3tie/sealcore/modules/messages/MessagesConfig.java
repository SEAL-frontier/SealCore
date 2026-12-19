package sealmc.swe3tie.sealcore.modules.messages;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Immutable configuration snapshot for {@code modules/messages/config.yml}.
 */
public record MessagesConfig(
    @NotNull String accentColor,
    @NotNull ChatConfig chat,
    @NotNull PrivateMessageConfig privateMessage,
    @NotNull CommandSpec msgCommand,
    @NotNull CommandSpec replyCommand
) {

    public static final String DEFAULT_ACCENT_COLOR = "<#9CC0D9>";
    public static final String DEFAULT_CHAT_FORMAT = "{PREFIX}{NAME}: {CHAT_COLOR}{MESSAGE}";
    public static final String DEFAULT_GROUP = "default";
    public static final String DEFAULT_GROUP_CHAT_COLOR = "<#b9c4d2>";
    public static final String OTHER_GROUP_CHAT_COLOR = "<white>";
    public static final String DEFAULT_PREFIX_PLACEHOLDER = "%luckperms_prefix%";
    public static final String DEFAULT_GROUP_PLACEHOLDER = "%luckperms_primary_group_name%";
    public static final String DEFAULT_PM_FORMAT =
        "<ACCENT_COLOR>{SENDER} <#b9c4d2>-> <ACCENT_COLOR>{PLAYER}: <white>{MESSAGE}";

    public record ChatConfig(
        boolean enabled,
        @NotNull String format,
        @NotNull String defaultGroup,
        @NotNull String defaultChatColor,
        @NotNull String otherChatColor,
        @NotNull String prefixPlaceholder,
        @NotNull String groupPlaceholder
    ) {
    }

    public record PrivateMessageConfig(@NotNull String format) {
    }

    public record CommandSpec(@NotNull String name, @NotNull List<String> aliases, @NotNull String permission) {
        public CommandSpec {
            aliases = List.copyOf(aliases);
        }
    }

    @NotNull
    public static MessagesConfig load(@Nullable ConfigurationSection section) {
        String accentColor = normalizeColorTag(
            section == null ? null : section.getString("accent-color"),
            DEFAULT_ACCENT_COLOR
        );

        ConfigurationSection chatSec = section == null ? null : section.getConfigurationSection("chat");
        boolean chatEnabled = chatSec == null || chatSec.getBoolean("enabled", true);
        String chatFormat = nonBlankOr(chatSec == null ? null : chatSec.getString("format"), DEFAULT_CHAT_FORMAT);
        String defaultGroup = nonBlankOr(chatSec == null ? null : chatSec.getString("default-group"), DEFAULT_GROUP);
        String defaultChatColor = normalizeColorTag(
            chatSec == null ? null : chatSec.getString("default-chat-color"),
            DEFAULT_GROUP_CHAT_COLOR
        );
        String otherChatColor = normalizeColorTag(
            chatSec == null ? null : chatSec.getString("other-chat-color"),
            OTHER_GROUP_CHAT_COLOR
        );
        String prefixPlaceholder = nonBlankOr(
            chatSec == null ? null : chatSec.getString("prefix-placeholder"),
            DEFAULT_PREFIX_PLACEHOLDER
        );
        String groupPlaceholder = nonBlankOr(
            chatSec == null ? null : chatSec.getString("group-placeholder"),
            DEFAULT_GROUP_PLACEHOLDER
        );

        ConfigurationSection pmSec = section == null ? null : section.getConfigurationSection("private-message");
        String pmFormat = nonBlankOr(pmSec == null ? null : pmSec.getString("format"), DEFAULT_PM_FORMAT);

        ConfigurationSection cmdsSec = section == null ? null : section.getConfigurationSection("commands");
        CommandSpec msgCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("msg"),
            "msg",
            List.of("w", "whisper", "tell"),
            "sealcore.messages.msg"
        );
        CommandSpec replyCmd = loadCommand(
            cmdsSec == null ? null : cmdsSec.getConfigurationSection("reply"),
            "r",
            List.of("reply"),
            "sealcore.messages.reply"
        );

        return new MessagesConfig(
            accentColor,
            new ChatConfig(
                chatEnabled,
                chatFormat,
                defaultGroup,
                defaultChatColor,
                otherChatColor,
                prefixPlaceholder,
                groupPlaceholder
            ),
            new PrivateMessageConfig(pmFormat),
            msgCmd,
            replyCmd
        );
    }

    @NotNull
    public static String normalizeColorTag(@Nullable String raw, @NotNull String fallback) {
        if (raw == null) return fallback;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return fallback;
        if (trimmed.startsWith("<") && trimmed.endsWith(">")) {
            return trimmed;
        }
        return "<" + trimmed + ">";
    }

    @NotNull
    private static CommandSpec loadCommand(
        @Nullable ConfigurationSection sec,
        @NotNull String defaultName,
        @NotNull List<String> defaultAliases,
        @NotNull String defaultPermission
    ) {
        if (sec == null) {
            return new CommandSpec(defaultName, defaultAliases, defaultPermission);
        }
        String name = nonBlankOr(sec.getString("name"), defaultName).toLowerCase(Locale.ROOT);
        List<String> aliases = sec.contains("aliases") ? sec.getStringList("aliases") : defaultAliases;
        String perm = sec.getString("permission", defaultPermission);
        if (perm == null) perm = defaultPermission;
        return new CommandSpec(name, aliases, perm.trim());
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        if (value == null) return fallback;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }
}
