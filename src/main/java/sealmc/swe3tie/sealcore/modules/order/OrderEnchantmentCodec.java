package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Pure Java canonical encoder/decoder for enchantment maps ({@code key=level;...}) and Roman numerals.
 */
public final class OrderEnchantmentCodec {

    private static final int[] ROMAN_VALUES = {1000, 900, 500, 400, 100, 90, 50, 40, 10, 9, 5, 4, 1};
    private static final String[] ROMAN_SYMBOLS = {"M", "CM", "D", "CD", "C", "XC", "L", "XL", "X", "IX", "V", "IV", "I"};

    private OrderEnchantmentCodec() {
    }

    @NotNull
    public static Map<String, Integer> normalize(@Nullable Map<String, Integer> raw) {
        if (raw == null || raw.isEmpty()) return Map.of();
        TreeMap<String, Integer> sorted = new TreeMap<>();
        for (Map.Entry<String, Integer> entry : raw.entrySet()) {
            String key = entry.getKey();
            Integer level = entry.getValue();
            if (key == null || key.isBlank() || level == null || level <= 0) continue;
            sorted.put(key.trim().toLowerCase(Locale.ROOT), level);
        }
        return sorted.isEmpty() ? Map.of() : Collections.unmodifiableMap(sorted);
    }

    @NotNull
    public static String encode(@Nullable Map<String, Integer> raw) {
        Map<String, Integer> normalized = normalize(raw);
        if (normalized.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> entry : normalized.entrySet()) {
            if (!sb.isEmpty()) sb.append(';');
            sb.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    @NotNull
    public static Map<String, Integer> decode(@Nullable String encoded) {
        if (encoded == null || encoded.isBlank()) return Map.of();
        TreeMap<String, Integer> sorted = new TreeMap<>();
        String[] parts = encoded.split(";");
        for (String part : parts) {
            if (part.isBlank()) continue;
            int eq = part.indexOf('=');
            if (eq <= 0 || eq >= part.length() - 1) continue;
            String key = part.substring(0, eq).trim().toLowerCase(Locale.ROOT);
            String valStr = part.substring(eq + 1).trim();
            if (key.isEmpty()) continue;
            try {
                int level = Integer.parseInt(valStr);
                if (level > 0) {
                    sorted.put(key, level);
                }
            } catch (NumberFormatException ignored) {
                // Skip malformed entries
            }
        }
        return sorted.isEmpty() ? Map.of() : Collections.unmodifiableMap(sorted);
    }

    public static boolean matchesExact(@Nullable Map<String, Integer> actual, @Nullable Map<String, Integer> required) {
        return normalize(actual).equals(normalize(required));
    }

    @NotNull
    public static String formatKeyName(@NotNull String key) {
        String path = key;
        int colon = path.indexOf(':');
        if (colon >= 0 && colon < path.length() - 1) {
            path = path.substring(colon + 1);
        }
        String[] words = path.replace('_', ' ').trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0)));
            if (word.length() > 1) {
                sb.append(word.substring(1).toLowerCase(Locale.ROOT));
            }
        }
        return sb.toString();
    }

    @NotNull
    public static String toRoman(int number) {
        if (number <= 0 || number > 3999) return Integer.toString(number);
        StringBuilder sb = new StringBuilder();
        int remaining = number;
        for (int i = 0; i < ROMAN_VALUES.length; i++) {
            while (remaining >= ROMAN_VALUES[i]) {
                sb.append(ROMAN_SYMBOLS[i]);
                remaining -= ROMAN_VALUES[i];
            }
        }
        return sb.toString();
    }
}
