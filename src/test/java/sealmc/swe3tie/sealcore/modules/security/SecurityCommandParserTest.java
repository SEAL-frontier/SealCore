package sealmc.swe3tie.sealcore.modules.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SecurityCommandParserTest {

    @Test
    void stripsOneLeadingSlashAndLowercases() {
        assertEquals("plugins", SecurityCommandParser.normalizeCommandText("/plugins"));
        assertEquals("plugins", SecurityCommandParser.normalizeCommandText("   /PLUGINS   "));
    }

    @Test
    void preservesWorldEditDoubleSlashAsSingleSlash() {
        assertEquals("/calc 1+1", SecurityCommandParser.normalizeCommandText("//calc 1+1"));
    }

    @Test
    void collapsesInternalWhitespace() {
        assertEquals("k admin add", SecurityCommandParser.normalizeCommandText("/k    admin\t add  "));
    }

    @Test
    void blankInputNormalizesToEmpty() {
        assertEquals("", SecurityCommandParser.normalizeCommandText(null));
        assertEquals("", SecurityCommandParser.normalizeCommandText("   "));
        assertEquals("", SecurityCommandParser.normalizeCommandText("/"));
    }

    @Test
    void splitsNamespaceFromBareToken() {
        SecurityCommandParser.ParsedCommand parsed =
            SecurityCommandParser.parse("/bukkit:plugins arg1");
        assertNotNull(parsed);
        assertEquals("bukkit:plugins arg1", parsed.normalizedLine());
        assertEquals("bukkit:plugins", parsed.firstToken());
        assertEquals("bukkit", parsed.namespace());
        assertEquals("plugins", parsed.bareToken());
        assertEquals("plugins arg1", parsed.bareLine());
    }

    @Test
    void leavesNamespaceNullForPlainCommands() {
        SecurityCommandParser.ParsedCommand parsed = SecurityCommandParser.parse("/home 2");
        assertNotNull(parsed);
        assertEquals("home", parsed.firstToken());
        assertNull(parsed.namespace());
        assertNull(parsed.bareToken());
        assertNull(parsed.bareLine());
    }

    @Test
    void parseReturnsNullForBlankInput() {
        assertNull(SecurityCommandParser.parse(null));
        assertNull(SecurityCommandParser.parse("  /  "));
    }

    @Test
    void detectsArgumentContext() {
        assertTrue(SecurityCommandParser.hasWhitespace("home 2"));
        assertFalse(SecurityCommandParser.hasWhitespace("home"));
        assertTrue(SecurityConfig.hasArgumentContext("/home 2"));
        assertFalse(SecurityConfig.hasArgumentContext("/home"));
        assertFalse(SecurityConfig.hasArgumentContext(null));
    }
}
