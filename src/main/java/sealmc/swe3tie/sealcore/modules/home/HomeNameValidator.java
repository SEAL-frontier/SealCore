package sealmc.swe3tie.sealcore.modules.home;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Map;

/**
 * Validates and checks per-player uniqueness for custom home names.
 */
public final class HomeNameValidator {

    public static final int MAX_LENGTH = 16;

    public enum ValidationError {
        TOO_LONG,
        INVALID_CHAR
    }

    /**
     * Result of validating user-entered home name text.
     * When {@code error == null && normalizedName == null}, the caller should reset the name to the slot number.
     */
    public record Result(@Nullable String normalizedName, @Nullable ValidationError error) {
        public boolean isValid() {
            return this.error == null;
        }
    }

    private HomeNameValidator() {
    }

    @NotNull
    public static Result validate(@Nullable String raw) {
        if (raw == null) {
            return new Result(null, null);
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return new Result(null, null);
        }
        if (trimmed.length() > MAX_LENGTH) {
            return new Result(null, ValidationError.TOO_LONG);
        }
        if (trimmed.equalsIgnoreCase("team") || isAllDigits(trimmed)) {
            return new Result(null, ValidationError.INVALID_CHAR);
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (!isAllowedChar(ch)) {
                return new Result(null, ValidationError.INVALID_CHAR);
            }
        }
        return new Result(trimmed, null);
    }

    private static boolean isAllDigits(@NotNull String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return !s.isEmpty();
    }

    public static boolean isAllowedChar(char ch) {
        return Character.isLetter(ch) || Character.isDigit(ch) || ch == ' ' || ch == '_' || ch == '-';
    }

    public static boolean isDuplicateName(
        @NotNull Map<Integer, HomeEntry> homes,
        int targetSlot,
        @NotNull String normalizedName
    ) {
        for (HomeEntry entry : homes.values()) {
            if (entry.slot() == targetSlot) continue;
            String existing = entry.name();
            if (existing != null && existing.equalsIgnoreCase(normalizedName)) {
                return true;
            }
        }
        return false;
    }
}
