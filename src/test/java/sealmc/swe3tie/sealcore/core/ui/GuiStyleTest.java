package sealmc.swe3tie.sealcore.core.ui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class GuiStyleTest {

    private static final String HEX = "<#9CC0D9>";

    @Test
    void expandsEveryAccentAlias() {
        assertEquals(HEX + "abc" + "</#9CC0D9>", GuiStyle.replaceAccent("<accent>abc</accent>"));
        assertEquals(HEX + "abc" + "</#9CC0D9>", GuiStyle.replaceAccent("<accent_color>abc</accent_color>"));
        assertEquals(HEX + "abc" + "</#9CC0D9>", GuiStyle.replaceAccent("<ACCENT_COLOR>abc</ACCENT_COLOR>"));
        assertEquals(HEX + "abc" + "</#9CC0D9>", GuiStyle.replaceAccent("<ACCENT>abc</ACCENT>"));
    }

    @Test
    void leavesPlainTextUntouched() {
        assertEquals("plain text", GuiStyle.replaceAccent("plain text"));
        assertEquals("<red>x", GuiStyle.replaceAccent("<red>x"));
    }

    @Test
    void doesNotReallocateWhenThereIsNoTag() {
        String text = "no tags here";
        assertSame(text, GuiStyle.replaceAccent(text));
    }

    @Test
    void expandsMultipleAliasesInOneLine() {
        assertEquals(HEX + "a" + HEX + "b", GuiStyle.replaceAccent("<accent>a<accent>b"));
    }
}
