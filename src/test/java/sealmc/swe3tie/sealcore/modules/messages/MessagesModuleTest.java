package sealmc.swe3tie.sealcore.modules.messages;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessagesModuleTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void configDefaultsMatchSpec() {
        MessagesConfig cfg = MessagesConfig.load(null);

        assertEquals("<#9CC0D9>", cfg.accentColor());
        assertTrue(cfg.chat().enabled());
        assertEquals("{PREFIX}{NAME}: {CHAT_COLOR}{MESSAGE}", cfg.chat().format());
        assertEquals("default", cfg.chat().defaultGroup());
        assertEquals("<#b9c4d2>", cfg.chat().defaultChatColor());
        assertEquals("<white>", cfg.chat().otherChatColor());
        assertEquals(
            "<ACCENT_COLOR>{SENDER} <#b9c4d2>-> <ACCENT_COLOR>{PLAYER}: <white>{MESSAGE}",
            cfg.privateMessage().format()
        );
        assertEquals("msg", cfg.msgCommand().name());
        assertTrue(cfg.msgCommand().aliases().contains("w"));
    }

    @Test
    void configNormalizesBareHexAndNamedColors() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("accent-color", "#123456");
        yaml.set("chat.default-chat-color", "#abcdef");
        yaml.set("chat.other-chat-color", "yellow");

        MessagesConfig cfg = MessagesConfig.load(yaml);
        assertEquals("<#123456>", cfg.accentColor());
        assertEquals("<#abcdef>", cfg.chat().defaultChatColor());
        assertEquals("<yellow>", cfg.chat().otherChatColor());
    }

    @Test
    void defaultGroupUsesDefaultChatColor() {
        MessagesConfig cfg = MessagesConfig.load(null);
        Component component = MessageFormatter.formatChat(cfg, "", "Alice", "default", "hello world");

        assertEquals("Alice: hello world", PLAIN.serialize(component));
        TextComponent messagePart = findLeafWithText(component, "hello world");
        assertEquals(TextColor.fromHexString("#b9c4d2"), messagePart.color());
    }

    @Test
    void blankOrNullGroupFallsBackToDefaultChatColor() {
        MessagesConfig cfg = MessagesConfig.load(null);
        Component component = MessageFormatter.formatChat(cfg, "", "Alice", null, "hi");

        assertEquals("Alice: hi", PLAIN.serialize(component));
        TextComponent messagePart = findLeafWithText(component, "hi");
        assertEquals(TextColor.fromHexString("#b9c4d2"), messagePart.color());
    }

    @Test
    void nonDefaultGroupUsesWhiteChatColor() {
        MessagesConfig cfg = MessagesConfig.load(null);
        Component component = MessageFormatter.formatChat(cfg, "&c[Admin] ", "Bob", "admin", "hello");

        assertEquals("[Admin] Bob: hello", PLAIN.serialize(component));
        TextComponent messagePart = findLeafWithText(component, "hello");
        assertEquals(NamedTextColor.WHITE, messagePart.color());
    }

    @Test
    void chatMessageDoesNotParsePlayerMiniMessageTags() {
        MessagesConfig cfg = MessagesConfig.load(null);
        Component component = MessageFormatter.formatChat(cfg, "", "Alice", "default", "<red>fake");

        assertEquals("Alice: <red>fake", PLAIN.serialize(component));
        TextComponent messagePart = findLeafWithText(component, "<red>fake");
        assertEquals(TextColor.fromHexString("#b9c4d2"), messagePart.color());
    }

    @Test
    void privateMessageUsesAccentArrowAndWhiteMessage() {
        MessagesConfig cfg = MessagesConfig.load(null);
        Component component = MessageFormatter.formatPrivateMessage(cfg, "Alice", "Bob", "secret <red>msg");

        assertEquals("Alice -> Bob: secret <red>msg", PLAIN.serialize(component));

        TextColor accent = TextColor.fromHexString("#9CC0D9");
        TextColor arrowColor = TextColor.fromHexString("#b9c4d2");

        TextComponent senderPart = findLeafWithText(component, "Alice");
        assertEquals(accent, senderPart.color());

        TextComponent arrowPart = findLeafWithText(component, "->");
        assertEquals(arrowColor, arrowPart.color());

        TextComponent targetPart = findLeafWithText(component, "Bob");
        assertEquals(accent, targetPart.color());

        TextComponent msgPart = findLeafWithText(component, "secret <red>msg");
        assertEquals(NamedTextColor.WHITE, msgPart.color());
    }

    private static TextComponent findLeafWithText(Component root, String expectedSubstring) {
        List<TextComponent> leaves = new ArrayList<>();
        collectTextComponents(root, leaves);
        return leaves.stream()
            .filter(c -> c.content().contains(expectedSubstring))
            .findFirst()
            .orElseThrow(() -> new AssertionError(
                "Could not find component containing '" + expectedSubstring + "' in: " + leaves
            ));
    }

    private static void collectTextComponents(Component component, List<TextComponent> out) {
        if (component instanceof TextComponent tc && !tc.content().isEmpty()) {
            out.add(tc);
        }
        for (Component child : component.children()) {
            collectTextComponents(child, out);
        }
        assertFalse(out.isEmpty() && component.children().isEmpty() && component instanceof TextComponent tc && !tc.content().isEmpty());
    }
}
