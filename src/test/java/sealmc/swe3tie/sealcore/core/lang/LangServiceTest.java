package sealmc.swe3tie.sealcore.core.lang;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LangServiceTest {

    private static final PlainTextComponentSerializer PLAIN = PlainTextComponentSerializer.plainText();

    @Test
    void resolvesBuiltInPrefixFromSelectedOrFallback() {
        TagResolver builtins = LangService.buildBuiltins(
            Map.of("core.prefix", List.of("<#9CC0D9>Seal</#9CC0D9> » ")),
            Map.of("core.prefix", List.of("Fallback » "))
        );

        Component rendered = LangService.renderLine("{PREFIX}<green>Hello {PLAYER}", null,
            TagResolver.resolver(Placeholder.unparsed("player", "Alex"), builtins));

        assertEquals("Seal » Hello Alex", PLAIN.serialize(rendered));
    }

    @Test
    void emptyPrefixRendersNothing() {
        TagResolver builtins = LangService.buildBuiltins(
            Map.of("core.prefix", List.of("")),
            Map.of("core.prefix", List.of("Fallback » "))
        );

        Component rendered = LangService.renderLine("{PREFIX}<green>Hello", null, builtins);
        assertEquals("Hello", PLAIN.serialize(rendered));
    }

    @Test
    void rendersLegacyAndHexPapiPlaceholders() {
        Function<String, String> papi = token -> switch (token) {
            case "%vault_prefix%" -> "§a[VIP] ";
            case "%hex_tag%" -> "&#9CC0D9[Hex]";
            case "%spigot_hex%" -> "§x§F§F§0§0§0§0[Red]";
            default -> token;
        };

        Component section = LangService.renderLine("%vault_prefix%Steve", papi, TagResolver.empty());
        assertEquals("[VIP] Steve", PLAIN.serialize(section));
        assertEquals(NamedTextColor.GREEN, firstColor(section));

        Component ampersandHex = LangService.renderLine("%hex_tag%", papi, TagResolver.empty());
        assertEquals("[Hex]", PLAIN.serialize(ampersandHex));
        assertEquals(TextColor.color(0x9CC0D9), firstColor(ampersandHex));

        Component spigotHex = LangService.renderLine("%spigot_hex%", papi, TagResolver.empty());
        assertEquals("[Red]", PLAIN.serialize(spigotHex));
        assertEquals(TextColor.color(0xFF0000), firstColor(spigotHex));
    }

    @Test
    void blocksMiniMessageTagInjectionFromPapiOutput() {
        Function<String, String> papi = token -> "%nick%".equals(token)
            ? "<red><click:run_command:'/op me'>Evil</click>"
            : token;

        Component rendered = LangService.renderLine("Hi %nick%", papi, TagResolver.empty());
        assertEquals("Hi <red><click:run_command:'/op me'>Evil</click>", PLAIN.serialize(rendered));
        assertNull(findClickEvent(rendered));
    }

    @Test
    void handlesLiteralPercentBeforePapiPlaceholder() {
        Function<String, String> papi = token -> "%player_name%".equals(token) ? "Steve" : token;

        Component rendered = LangService.renderLine("50% done %player_name%", papi, TagResolver.empty());
        assertEquals("50% done Steve", PLAIN.serialize(rendered));
    }

    @Test
    void escapesPapiInsideMiniMessageTagAttributes() {
        Function<String, String> papi = token -> "%player_name%".equals(token) ? "<red>Steve" : token;

        Component rendered = LangService.renderLine("<hover:show_text:'%player_name%'>Info</hover>", papi, TagResolver.empty());
        assertEquals("Info", PLAIN.serialize(rendered));
        HoverEvent<?> hover = rendered.hoverEvent();
        assertNotNull(hover);
        assertEquals("<red>Steve", PLAIN.serialize((Component) hover.value()));
    }

    @Test
    void convertsNestedBracesWithoutSwallowingInnerPlaceholder() {
        Component rendered = LangService.renderLine("{{PLAYER}}", null,
            TagResolver.resolver(Placeholder.unparsed("player", "Alex")));
        assertEquals("{Alex}", PLAIN.serialize(rendered));
    }

    @Test
    void rendersPapiNormallyAfterLiteralLessThan() {
        Function<String, String> papi = token -> "%player_name%".equals(token) ? "§bSteve" : token;

        Component rendered = LangService.renderLine("1 < 2 %player_name%", papi, TagResolver.empty());
        assertEquals("1 < 2 Steve", PLAIN.serialize(rendered));
        assertEquals(NamedTextColor.AQUA, firstColor(rendered));
    }

    @Test
    void escapesQuotesAndBackslashesInsideAttributePapi() {
        Function<String, String> papi = token -> switch (token) {
            case "%msg%" -> "a'b\"c\\<red>";
            case "%end%" -> "end'";
            default -> token;
        };

        Component hover = LangService.renderLine("<hover:show_text:'%msg%'>Info</hover>", papi, TagResolver.empty());
        assertNotNull(hover.hoverEvent());
        assertEquals("a'b\"c\\<red>", PLAIN.serialize((Component) hover.hoverEvent().value()));

        Component hoverEnd = LangService.renderLine("<hover:show_text:'%end%'>Info</hover>", papi, TagResolver.empty());
        assertNotNull(hoverEnd.hoverEvent());
        assertEquals("end'", PLAIN.serialize((Component) hoverEnd.hoverEvent().value()));

        Component click = LangService.renderLine("<click:suggest_command:'%msg%'>Run</click>", papi, TagResolver.empty());
        assertNotNull(click.clickEvent());
        assertEquals("a'b\"c\\<red>", ((ClickEvent.Payload.Text) click.clickEvent().payload()).value());
    }

    @Test
    void rendersMixedSectionAndAmpersandCodes() {
        Function<String, String> papi = token -> "%rank%".equals(token) ? "§a[A]&c[B]" : token;

        Component rendered = LangService.renderLine("%rank%", papi, TagResolver.empty());
        assertEquals("[A][B]", PLAIN.serialize(rendered));
        assertEquals(NamedTextColor.GREEN, firstColor(rendered));
        assertEquals(NamedTextColor.RED, lastColor(rendered));
    }

    @Test
    void detectsEmptyLinesUniformly() {
        assertTrue(LangService.isEmptyLines(null));
        assertTrue(LangService.isEmptyLines(List.of()));
        assertTrue(LangService.isEmptyLines(List.of("")));
        assertFalse(LangService.isEmptyLines(List.of("", "second")));
        assertFalse(LangService.isEmptyLines(List.of("hello")));
    }

    private static TextColor firstColor(Component component) {
        if (component.color() != null) return component.color();
        for (Component child : component.children()) {
            TextColor found = firstColor(child);
            if (found != null) return found;
        }
        return null;
    }

    private static TextColor lastColor(Component component) {
        TextColor last = component.color();
        for (Component child : component.children()) {
            TextColor childColor = lastColor(child);
            if (childColor != null) last = childColor;
        }
        return last;
    }

    private static ClickEvent findClickEvent(Component component) {
        if (component.clickEvent() != null) return component.clickEvent();
        for (Component child : component.children()) {
            ClickEvent found = findClickEvent(child);
            if (found != null) return found;
        }
        return null;
    }
}
