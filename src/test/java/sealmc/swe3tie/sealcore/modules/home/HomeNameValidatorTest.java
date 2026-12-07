package sealmc.swe3tie.sealcore.modules.home;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HomeNameValidatorTest {

    @Test
    void treatsBlankInputAsSlotNumberReset() {
        HomeNameValidator.Result nullRes = HomeNameValidator.validate(null);
        HomeNameValidator.Result blankRes = HomeNameValidator.validate("   ");
        assertTrue(nullRes.isValid());
        assertNull(nullRes.normalizedName());
        assertTrue(blankRes.isValid());
        assertNull(blankRes.normalizedName());
    }

    @Test
    void acceptsUnicodeLettersDigitsSpacesAndSeparators() {
        HomeNameValidator.Result res1 = HomeNameValidator.validate("  Nhà chính  ");
        HomeNameValidator.Result res2 = HomeNameValidator.validate("Farm_2-Alpha");
        assertTrue(res1.isValid());
        assertEquals("Nhà chính", res1.normalizedName());
        assertTrue(res2.isValid());
        assertEquals("Farm_2-Alpha", res2.normalizedName());
    }

    @Test
    void rejectsTooLongAndUnsupportedCharacters() {
        HomeNameValidator.Result tooLong = HomeNameValidator.validate("12345678901234567");
        HomeNameValidator.Result badChar = HomeNameValidator.validate("<red>home");
        assertFalse(tooLong.isValid());
        assertEquals(HomeNameValidator.ValidationError.TOO_LONG, tooLong.error());
        assertFalse(badChar.isValid());
        assertEquals(HomeNameValidator.ValidationError.INVALID_CHAR, badChar.error());
    }

    @Test
    void detectsCaseInsensitiveDuplicatesOnOtherSlotsOnly() {
        UUID player = UUID.randomUUID();
        Map<Integer, HomeEntry> homes = Map.of(
            1, new HomeEntry(player, 1, "Base", "world", 0, 64, 0, 0f, 0f, 1L),
            2, new HomeEntry(player, 2, null, "world", 10, 64, 10, 0f, 0f, 1L)
        );
        assertFalse(HomeNameValidator.isDuplicateName(homes, 1, "base"));
        assertTrue(HomeNameValidator.isDuplicateName(homes, 2, "BASE"));
        assertFalse(HomeNameValidator.isDuplicateName(homes, 2, "Mine"));
    }
}
