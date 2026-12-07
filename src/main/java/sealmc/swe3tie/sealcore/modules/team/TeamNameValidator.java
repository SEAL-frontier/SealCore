package sealmc.swe3tie.sealcore.modules.team;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Pure validation helper for player-chosen team names ({@code 3..16} ASCII alphanumeric, {@code _}, or {@code -}).
 */
public final class TeamNameValidator {

    public static final int MIN_LENGTH = 3;
    public static final int MAX_LENGTH = 16;

    public enum ValidationError {
        TOO_SHORT,
        TOO_LONG,
        INVALID_CHAR
    }

    public record Result(@Nullable String normalizedName, @Nullable ValidationError error) {
        public boolean isValid() {
            return this.error == null && this.normalizedName != null;
        }
    }

    private TeamNameValidator() {
    }

    @NotNull
    public static Result validate(@Nullable String raw) {
        if (raw == null) {
            return new Result(null, ValidationError.TOO_SHORT);
        }
        String trimmed = raw.trim();
        if (trimmed.length() < MIN_LENGTH) {
            return new Result(null, ValidationError.TOO_SHORT);
        }
        if (trimmed.length() > MAX_LENGTH) {
            return new Result(null, ValidationError.TOO_LONG);
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (!isAllowedChar(ch)) {
                return new Result(null, ValidationError.INVALID_CHAR);
            }
        }
        return new Result(trimmed, null);
    }

    public static boolean isAllowedChar(char ch) {
        return (ch >= 'a' && ch <= 'z')
            || (ch >= 'A' && ch <= 'Z')
            || (ch >= '0' && ch <= '9')
            || ch == '_'
            || ch == '-';
    }
}
