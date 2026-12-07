package sealmc.swe3tie.sealcore.modules.team;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamNameValidatorTest {

    @Test
    void acceptsValidAlphanumericUnderscoreAndHyphenNames() {
        TeamNameValidator.Result res = TeamNameValidator.validate("  Alpha_Team-1  ");
        assertTrue(res.isValid());
        assertEquals("Alpha_Team-1", res.normalizedName());
    }

    @Test
    void rejectsTooShortTooLongAndInvalidChars() {
        TeamNameValidator.Result shortRes = TeamNameValidator.validate("ab");
        TeamNameValidator.Result longRes = TeamNameValidator.validate("12345678901234567");
        TeamNameValidator.Result spaceRes = TeamNameValidator.validate("My Team");
        TeamNameValidator.Result unicodeRes = TeamNameValidator.validate("Đội1");

        assertFalse(shortRes.isValid());
        assertEquals(TeamNameValidator.ValidationError.TOO_SHORT, shortRes.error());

        assertFalse(longRes.isValid());
        assertEquals(TeamNameValidator.ValidationError.TOO_LONG, longRes.error());

        assertFalse(spaceRes.isValid());
        assertEquals(TeamNameValidator.ValidationError.INVALID_CHAR, spaceRes.error());

        assertFalse(unicodeRes.isValid());
        assertEquals(TeamNameValidator.ValidationError.INVALID_CHAR, unicodeRes.error());
    }
}
