package sealmc.swe3tie.sealcore.core.ui;

import org.jetbrains.annotations.NotNull;

/**
 * Shared text normalisation for GUI configuration strings.
 *
 * <p>Every module used to carry its own copy of the accent substitution, and they disagreed: some
 * supported {@code <accent>}, some also {@code <accent_color>} in both cases, and one supported only the
 * lowercase tag. Bundled configs only use {@code <accent>}, so the union is applied everywhere and the
 * result is identical for every existing file.</p>
 */
public final class GuiStyle {

    /** Accent colour used by the bundled GUIs. */
    public static final String ACCENT_HEX = "<#9CC0D9>";
    public static final String ACCENT_CLOSE = "</#9CC0D9>";

    private GuiStyle() {
    }

    /** Replaces every supported accent alias with the explicit hex tag. Pure and side-effect free. */
    @NotNull
    public static String replaceAccent(@NotNull String text) {
        if (text.indexOf('<') < 0) return text;
        return text
            .replace("<accent>", ACCENT_HEX)
            .replace("</accent>", ACCENT_CLOSE)
            .replace("<accent_color>", ACCENT_HEX)
            .replace("</accent_color>", ACCENT_CLOSE)
            .replace("<ACCENT_COLOR>", ACCENT_HEX)
            .replace("</ACCENT_COLOR>", ACCENT_CLOSE)
            .replace("<ACCENT>", ACCENT_HEX)
            .replace("</ACCENT>", ACCENT_CLOSE);
    }
}
