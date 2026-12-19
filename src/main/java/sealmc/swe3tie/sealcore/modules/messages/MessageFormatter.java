package sealmc.swe3tie.sealcore.modules.messages;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/**
 * Pure formatting helpers for public chat and private messages ({@code /msg}, {@code /w}, {@code /r}).
 */
public final class MessageFormatter {

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final MiniMessage SAFE_PREFIX_MINI = MiniMessage.builder()
        .tags(TagResolver.resolver(
            StandardTags.color(),
            StandardTags.decorations(),
            StandardTags.gradient(),
            StandardTags.rainbow(),
            StandardTags.reset(),
            StandardTags.transition()
        ))
        .build();
    private static final LegacyComponentSerializer LEGACY_SECTION = LegacyComponentSerializer.builder()
        .character('§')
        .hexColors()
        .useUnusualXRepeatedCharacterHexFormat()
        .build();
    private static final LegacyComponentSerializer LEGACY_AMPERSAND = LegacyComponentSerializer.builder()
        .character('&')
        .hexColors()
        .useUnusualXRepeatedCharacterHexFormat()
        .build();

    private MessageFormatter() {
    }

    public static boolean isDefaultGroup(@Nullable String group, @NotNull String defaultGroup) {
        if (group == null || group.isBlank()) {
            return true;
        }
        return group.trim().equalsIgnoreCase(defaultGroup.trim());
    }

    @NotNull
    public static String resolveChatColor(@NotNull MessagesConfig.ChatConfig chat, @Nullable String group) {
        return isDefaultGroup(group, chat.defaultGroup()) ? chat.defaultChatColor() : chat.otherChatColor();
    }

    @NotNull
    public static Component parsePrefix(@Nullable String rawPrefix) {
        if (rawPrefix == null || rawPrefix.isEmpty()) {
            return Component.empty();
        }
        boolean hasSection = rawPrefix.indexOf('§') >= 0;
        boolean hasAmp = rawPrefix.indexOf('&') >= 0;
        if (hasSection && hasAmp) {
            return LEGACY_AMPERSAND.deserialize(LEGACY_AMPERSAND.serialize(LEGACY_SECTION.deserialize(rawPrefix)));
        }
        if (hasSection) {
            return LEGACY_SECTION.deserialize(rawPrefix);
        }
        if (hasAmp) {
            return LEGACY_AMPERSAND.deserialize(rawPrefix);
        }
        return SAFE_PREFIX_MINI.deserialize(rawPrefix);
    }

    @NotNull
    public static Component formatChat(
        @NotNull MessagesConfig cfg,
        @Nullable String rawPrefix,
        @NotNull String playerName,
        @Nullable String group,
        @NotNull String plainMessage
    ) {
        String chatColor = resolveChatColor(cfg.chat(), group);
        String template = applyColorTokens(cfg.chat().format(), cfg.accentColor(), chatColor);
        template = convertBraces(template);
        return MINI.deserialize(
            template,
            Placeholder.component("prefix", parsePrefix(rawPrefix)),
            Placeholder.unparsed("name", playerName),
            Placeholder.unparsed("message", plainMessage)
        );
    }

    @NotNull
    public static Component formatPrivateMessage(
        @NotNull MessagesConfig cfg,
        @NotNull String senderName,
        @NotNull String targetName,
        @NotNull String plainMessage
    ) {
        String template = applyColorTokens(cfg.privateMessage().format(), cfg.accentColor(), cfg.chat().otherChatColor());
        template = convertBraces(template);
        return MINI.deserialize(
            template,
            Placeholder.unparsed("sender", senderName),
            Placeholder.unparsed("player", targetName),
            Placeholder.unparsed("message", plainMessage)
        );
    }

    @NotNull
    static String applyColorTokens(@NotNull String template, @NotNull String accentColor, @NotNull String chatColor) {
        String result = replaceIgnoreCase(template, "{ACCENT_COLOR}", accentColor);
        result = replaceIgnoreCase(result, "<ACCENT_COLOR>", accentColor);
        result = replaceIgnoreCase(result, "{CHAT_COLOR}", chatColor);
        result = replaceIgnoreCase(result, "<CHAT_COLOR>", chatColor);
        return result;
    }

    @NotNull
    static String convertBraces(@NotNull String text) {
        int openIdx = text.indexOf('{');
        if (openIdx < 0) return text;

        StringBuilder sb = new StringBuilder(text.length() + 16);
        int cursor = 0;
        while (openIdx >= 0) {
            int closeIdx = text.indexOf('}', openIdx + 1);
            if (closeIdx < 0) break;

            sb.append(text, cursor, openIdx);
            String inner = text.substring(openIdx + 1, closeIdx);
            if (!inner.isEmpty() && isTagIdentifier(inner)) {
                sb.append('<').append(inner.toLowerCase(Locale.ROOT)).append('>');
            } else {
                sb.append('{').append(inner).append('}');
            }
            cursor = closeIdx + 1;
            openIdx = text.indexOf('{', cursor);
        }
        sb.append(text, cursor, text.length());
        return sb.toString();
    }

    private static boolean isTagIdentifier(@NotNull String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-') return false;
        }
        return true;
    }

    @NotNull
    private static String replaceIgnoreCase(@NotNull String source, @NotNull String target, @NotNull String replacement) {
        int targetLen = target.length();
        if (targetLen == 0) return source;
        String lowerSource = source.toLowerCase(Locale.ROOT);
        String lowerTarget = target.toLowerCase(Locale.ROOT);
        int idx = lowerSource.indexOf(lowerTarget);
        if (idx < 0) return source;

        StringBuilder sb = new StringBuilder(source.length() + 16);
        int cursor = 0;
        while (idx >= 0) {
            sb.append(source, cursor, idx).append(replacement);
            cursor = idx + targetLen;
            idx = lowerSource.indexOf(lowerTarget, cursor);
        }
        sb.append(source, cursor, source.length());
        return sb.toString();
    }
}
