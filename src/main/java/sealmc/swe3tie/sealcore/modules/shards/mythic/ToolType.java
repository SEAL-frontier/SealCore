package sealmc.swe3tie.sealcore.modules.shards.mythic;

import org.bukkit.Material;
import java.util.Locale;
import java.util.regex.Pattern;

enum ToolType {
    AMETHYST_PICKAXE(Material.NETHERITE_PICKAXE, true),
    AMETHYST_SHOVEL(Material.NETHERITE_SHOVEL, true),
    AMETHYST_AXE(Material.NETHERITE_AXE, true),
    AMETHYST_SELL_AXE(Material.NETHERITE_AXE, false),
    AMETHYST_BUCKET(Material.BUCKET, false);

    final Material material;
    final boolean timed;
    final String id = name().toLowerCase(Locale.ROOT);

    ToolType(Material material, boolean timed) {
        this.material = material;
        this.timed = timed;
    }

    static ToolType find(String id) {
        for (ToolType type : values()) if (type.id.equals(id)) return type;
        return null;
    }

    private static final Pattern NUMBER = Pattern.compile("[0-9]+");
    private static final Pattern PART = Pattern.compile("([0-9]+)([dhms])", Pattern.CASE_INSENSITIVE);

    long budget(String input, long now) {
        if (input == null || input.isEmpty()) throw new IllegalArgumentException();
        try {
            if (!timed) {
                if (!NUMBER.matcher(input).matches()) throw new IllegalArgumentException();
                int uses = Integer.parseInt(input);
                if (uses < 1) throw new IllegalArgumentException();
                return uses;
            }
            long seconds = 0;
            if (NUMBER.matcher(input).matches()) {
                seconds = Long.parseLong(input);
            } else {
                var parts = PART.matcher(input);
                int end = 0;
                while (end < input.length()) {
                    if (!parts.region(end, input.length()).lookingAt()) throw new IllegalArgumentException();
                    long factor = switch (Character.toLowerCase(parts.group(2).charAt(0))) {
                        case 'd' -> 86400;
                        case 'h' -> 3600;
                        case 'm' -> 60;
                        default -> 1;
                    };
                    seconds = Math.addExact(seconds, Math.multiplyExact(Long.parseLong(parts.group(1)), factor));
                    end = parts.end();
                }
            }
            if (seconds <= 0) throw new IllegalArgumentException();
            return Math.addExact(now, Math.multiplyExact(seconds, 1000L));
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Duration overflow", ex);
        }
    }

    static String time(long millis) {
        long s = millis <= 0 ? 0 : 1 + (millis - 1) / 1000;
        return (s >= 86400 ? s / 86400 + "d " : "")
            + (s >= 3600 ? s / 3600 % 24 + "h " : "")
            + (s >= 60 ? s / 60 % 60 + "m " : "") + s % 60 + "s";
    }
}
