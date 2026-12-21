package sealmc.swe3tie.sealcore.core.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StringsTest {

    @Test
    void nonBlankOrFallsBackForNullAndBlank() {
        assertEquals("fallback", Strings.nonBlankOr(null, "fallback"));
        assertEquals("fallback", Strings.nonBlankOr("", "fallback"));
        assertEquals("fallback", Strings.nonBlankOr("   ", "fallback"));
    }

    @Test
    void nonBlankOrTrimsRealValues() {
        assertEquals("value", Strings.nonBlankOr("  value  ", "fallback"));
    }

    @Test
    void nonBlankOrRawKeepsInnerWhitespace() {
        assertEquals(" a b ", Strings.nonBlankOrRaw(" a b ", "fallback"));
        assertEquals("fallback", Strings.nonBlankOrRaw("  ", "fallback"));
    }

    @Test
    void nonNullOrKeepsIntentionalBlanks() {
        assertEquals("", Strings.nonNullOr("", "fallback"));
        assertEquals(" ", Strings.nonNullOr(" ", "fallback"));
        assertEquals("fallback", Strings.nonNullOr(null, "fallback"));
    }
}
