package sealmc.swe3tie.sealcore.core.text;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Small string fallbacks shared by module config loaders.
 * <p>
 * Every config loader used to carry its own copy of these; keeping one implementation guarantees a
 * blank YAML value falls back to the same default everywhere.
 */
public final class Strings {

    private Strings() {
    }

    /** @return {@code value} trimmed, or {@code fallback} when {@code value} is {@code null} or blank. */
    @NotNull
    public static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        if (value == null) return fallback;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    /** @return {@code value} unchanged, or {@code fallback} when {@code value} is {@code null} or blank. */
    @NotNull
    public static String nonBlankOrRaw(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value;
    }

    /**
     * @return {@code value} when non-{@code null}, otherwise {@code fallback}. Unlike
     *         {@link #nonBlankOr} this keeps intentional blank/whitespace values.
     */
    @NotNull
    public static String nonNullOr(@Nullable String value, @NotNull String fallback) {
        return value != null ? value : fallback;
    }
}
