package sealmc.swe3tie.sealcore.modules.security;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Normalises raw command input into the canonical form the rule matcher works on.
 *
 * <p>Extracted from {@link SecurityConfig} so the parsing rules are testable on their own and the
 * configuration record stays a data holder.</p>
 */
final class SecurityCommandParser {

    private SecurityCommandParser() {
    }

    /** A command line split into the parts rules match against. */
    record ParsedCommand(
        @NotNull String normalizedLine,
        @NotNull String firstToken,
        @Nullable String namespace,
        @Nullable String bareToken,
        @Nullable String bareLine
    ) {
    }

    @Nullable
    static ParsedCommand parse(@Nullable String rawInput) {
        String normalizedLine = normalizeCommandText(rawInput);
        if (normalizedLine.isEmpty()) return null;

        int space = normalizedLine.indexOf(' ');
        String firstToken = space < 0 ? normalizedLine : normalizedLine.substring(0, space);
        String rest = space < 0 ? "" : normalizedLine.substring(space);

        int colon = firstToken.indexOf(':');
        if (colon >= 0) {
            String ns = firstToken.substring(0, colon);
            String bare = firstToken.substring(colon + 1);
            return new ParsedCommand(normalizedLine, firstToken, ns, bare, bare + rest);
        }
        return new ParsedCommand(normalizedLine, firstToken, null, null, null);
    }

    /**
     * Trims whitespace, removes at most ONE leading command slash (preserving WorldEdit's {@code //}
     * as {@code /}), collapses internal whitespace, and lowercases.
     */
    @NotNull
    static String normalizeCommandText(@Nullable String raw) {
        if (raw == null || raw.isBlank()) return "";
        String s = stripSingleLeadingSlashAndSpaces(raw);
        if (s.isEmpty()) return "";

        StringBuilder sb = new StringBuilder(s.length());
        boolean prevSpace = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                if (!prevSpace) {
                    sb.append(' ');
                    prevSpace = true;
                }
            } else {
                sb.append(Character.toLowerCase(c));
                prevSpace = false;
            }
        }
        int len = sb.length();
        if (len > 0 && sb.charAt(len - 1) == ' ') {
            sb.setLength(len - 1);
        }
        return sb.toString();
    }

    @NotNull
    static String stripSingleLeadingSlashAndSpaces(@NotNull String raw) {
        int i = 0;
        int len = raw.length();
        while (i < len && Character.isWhitespace(raw.charAt(i))) {
            i++;
        }
        if (i < len && raw.charAt(i) == '/') {
            i++;
        }
        while (i < len && Character.isWhitespace(raw.charAt(i))) {
            i++;
        }
        return raw.substring(i);
    }

    static boolean hasWhitespace(@NotNull String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) return true;
        }
        return false;
    }
}
