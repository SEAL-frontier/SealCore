package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Immutable GUI configuration for {@code modules/teleport/gui/tpa-gui.yml}.
 */
public record TpaGuiConfig(
    int rows,
    @NotNull String sendTitle,
    @NotNull String acceptTitle,
    @NotNull String regionName,
    @NotNull String overworldName,
    @NotNull String netherName,
    @NotNull String endName,
    @NotNull SimpleButton cancelButton,
    @NotNull SimpleButton regionButton,
    @NotNull HeadButton headButton,
    @NotNull WorldButton worldButton,
    @NotNull ConfirmButton confirmButton
) {

    public static final int DEFAULT_ROWS = 3;
    public static final String DEFAULT_SEND_TITLE = "<dark_gray>хáᴄ ɴʜậɴ ʏêᴜ ᴄầᴜ";
    public static final String DEFAULT_ACCEPT_TITLE = "<dark_gray>ᴄʜấᴘ ɴʜậɴ ʏêᴜ ᴄầᴜ";

    public enum Mode {
        TPA_SEND,
        TPAHERE_SEND,
        TPA_ACCEPT,
        TPAHERE_ACCEPT;

        public boolean isAccept() {
            return this == TPA_ACCEPT || this == TPAHERE_ACCEPT;
        }
    }

    public record SimpleButton(int slot, @NotNull Material material, @NotNull String name, @NotNull List<String> lore) {
        public SimpleButton {
            lore = List.copyOf(lore);
        }
    }

    public record HeadButton(
        int slot,
        @NotNull String name,
        @NotNull List<String> loreTpaSend,
        @NotNull List<String> loreTpahereSend,
        @NotNull List<String> loreTpaAccept,
        @NotNull List<String> loreTpahereAccept
    ) {
        public HeadButton {
            loreTpaSend = List.copyOf(loreTpaSend);
            loreTpahereSend = List.copyOf(loreTpahereSend);
            loreTpaAccept = List.copyOf(loreTpaAccept);
            loreTpahereAccept = List.copyOf(loreTpahereAccept);
        }

        @NotNull
        public List<String> loreFor(@NotNull Mode mode) {
            return switch (mode) {
                case TPA_SEND -> this.loreTpaSend;
                case TPAHERE_SEND -> this.loreTpahereSend;
                case TPA_ACCEPT -> this.loreTpaAccept;
                case TPAHERE_ACCEPT -> this.loreTpahereAccept;
            };
        }
    }

    public record WorldButton(int slot, @NotNull String name, @NotNull List<String> lore) {
        public WorldButton {
            lore = List.copyOf(lore);
        }
    }

    public record ConfirmButton(
        int slot,
        @NotNull Material material,
        @NotNull String nameSend,
        @NotNull String nameAccept,
        @NotNull List<String> loreTpaSend,
        @NotNull List<String> loreTpahereSend,
        @NotNull List<String> loreTpaAccept,
        @NotNull List<String> loreTpahereAccept
    ) {
        public ConfirmButton {
            loreTpaSend = List.copyOf(loreTpaSend);
            loreTpahereSend = List.copyOf(loreTpahereSend);
            loreTpaAccept = List.copyOf(loreTpaAccept);
            loreTpahereAccept = List.copyOf(loreTpahereAccept);
        }

        @NotNull
        public String nameFor(@NotNull Mode mode) {
            return mode.isAccept() ? this.nameAccept : this.nameSend;
        }

        @NotNull
        public List<String> loreFor(@NotNull Mode mode) {
            return switch (mode) {
                case TPA_SEND -> this.loreTpaSend;
                case TPAHERE_SEND -> this.loreTpahereSend;
                case TPA_ACCEPT -> this.loreTpaAccept;
                case TPAHERE_ACCEPT -> this.loreTpahereAccept;
            };
        }
    }

    public int size() {
        return this.rows * 9;
    }

    @NotNull
    public String titleFor(@NotNull Mode mode) {
        return mode.isAccept() ? this.acceptTitle : this.sendTitle;
    }

    @NotNull
    public String worldDisplayName(@NotNull World.Environment environment) {
        return switch (environment) {
            case NETHER -> this.netherName;
            case THE_END -> this.endName;
            default -> this.overworldName;
        };
    }

    @NotNull
    public static Material worldMaterial(@NotNull World.Environment environment) {
        return switch (environment) {
            case NETHER -> Material.NETHERRACK;
            case THE_END -> Material.END_STONE;
            default -> Material.GRASS_BLOCK;
        };
    }

    @NotNull
    public static TpaGuiConfig load(@Nullable YamlConfiguration config) {
        int rows = config == null ? DEFAULT_ROWS : Math.clamp(config.getInt("rows", DEFAULT_ROWS), 1, 6);
        ConfigurationSection titles = config == null ? null : config.getConfigurationSection("titles");
        String sendTitle = readStr(titles, "send", DEFAULT_SEND_TITLE);
        String acceptTitle = readStr(titles, "accept", DEFAULT_ACCEPT_TITLE);

        String regionName = config == null ? "Hanoi" : nonBlankOr(config.getString("region-name"), "Hanoi");
        ConfigurationSection worldNames = config == null ? null : config.getConfigurationSection("world-names");
        String overworldName = readStr(worldNames, "overworld", "Overworld");
        String netherName = readStr(worldNames, "nether", "Địa ngục");
        String endName = readStr(worldNames, "the-end", "The End");

        ConfigurationSection items = config == null ? null : config.getConfigurationSection("items");

        ConfigurationSection cancelSec = items == null ? null : items.getConfigurationSection("cancel");
        SimpleButton cancel = new SimpleButton(
            readSlot(cancelSec, 10),
            readMaterial(cancelSec, Material.RED_STAINED_GLASS_PANE),
            readStr(cancelSec, "name", "<red>ʜᴜỷ ʙỏ"),
            readList(cancelSec, "lore", List.of("<white>Nhấp để huỷ yêu cầu"))
        );

        ConfigurationSection regionSec = items == null ? null : items.getConfigurationSection("region");
        SimpleButton region = new SimpleButton(
            readSlot(regionSec, 12),
            readMaterial(regionSec, Material.FEATHER),
            readStr(regionSec, "name", "<#9CC0D9>ᴋʜᴜ ᴠựᴄ"),
            readList(regionSec, "lore", List.of("<white>{REGION} <dark_gray>(%player_ping%)"))
        );

        ConfigurationSection headSec = items == null ? null : items.getConfigurationSection("player-head");
        HeadButton head = new HeadButton(
            readSlot(headSec, 13),
            readStr(headSec, "name", "<#9CC0D9>{PLAYER_NAME_LOW_CAPS}"),
            readList(headSec, "lore-tpa-send", List.of("<white>Bạn đang dịch chuyển đến người chơi này")),
            readList(headSec, "lore-tpahere-send", List.of("<white>Người chơi này đang dịch chuyển đến bạn")),
            readList(headSec, "lore-tpa-accept", List.of("<white>Người chơi này đang dịch chuyển đến bạn")),
            readList(headSec, "lore-tpahere-accept", List.of("<white>Bạn đang dịch chuyển đến người chơi này"))
        );

        ConfigurationSection worldSec = items == null ? null : items.getConfigurationSection("world");
        WorldButton world = new WorldButton(
            readSlot(worldSec, 14),
            readStr(worldSec, "name", "<#9CC0D9>ᴛʜế ɢɪớɪ"),
            readList(worldSec, "lore", List.of("<white>{WORLD}"))
        );

        ConfigurationSection confirmSec = items == null ? null : items.getConfigurationSection("confirm");
        ConfirmButton confirm = new ConfirmButton(
            readSlot(confirmSec, 16),
            readMaterial(confirmSec, Material.LIME_STAINED_GLASS_PANE),
            readStr(confirmSec, "name-send", "<green>хáᴄ ɴʜậɴ"),
            readStr(confirmSec, "name-accept", "<green>ᴄʜấᴘ ɴʜậɴ"),
            readList(confirmSec, "lore-tpa-send", List.of("<white>Nhấp để gửi yêu cầu dịch chuyển tới <#9CC0D9>{PLAYER}")),
            readList(confirmSec, "lore-tpahere-send", List.of("<white>Nhấp để dịch chuyển <#9CC0D9>{PLAYER} <white>tới bạn")),
            readList(confirmSec, "lore-tpa-accept", List.of("<white>Nhấp để dịch chuyển <#9CC0D9>{PLAYER} <white>tới bạn")),
            readList(confirmSec, "lore-tpahere-accept", List.of("<white>Nhấp để dịch chuyển tới <#9CC0D9>{PLAYER}"))
        );

        return new TpaGuiConfig(
            rows, sendTitle, acceptTitle,
            regionName, overworldName, netherName, endName,
            cancel, region, head, world, confirm
        );
    }

    private static int readSlot(@Nullable ConfigurationSection sec, int defaultZeroBasedSlot) {
        if (sec == null || !sec.contains("slot")) return defaultZeroBasedSlot;
        return Math.max(0, sec.getInt("slot") - 1);
    }

    @NotNull
    private static Material readMaterial(@Nullable ConfigurationSection sec, @NotNull Material fallback) {
        if (sec == null) return fallback;
        String raw = sec.getString("material");
        if (raw == null || raw.isBlank()) return fallback;
        String clean = raw.trim();
        if (clean.regionMatches(true, 0, "minecraft:", 0, 10)) {
            clean = clean.substring(10);
        }
        try {
            Material mat = Material.valueOf(clean.toUpperCase(Locale.ROOT));
            return (mat.isItem() && !mat.isAir()) ? mat : fallback;
        } catch (IllegalArgumentException ignored) {
            Material mat = Material.matchMaterial(raw);
            return (mat != null && mat.isItem() && !mat.isAir()) ? mat : fallback;
        }
    }

    @NotNull
    private static String readStr(@Nullable ConfigurationSection sec, @NotNull String key, @NotNull String fallback) {
        if (sec == null) return fallback;
        String val = sec.getString(key, fallback);
        return val == null ? fallback : val;
    }

    @NotNull
    private static List<String> readList(@Nullable ConfigurationSection sec, @NotNull String key, @NotNull List<String> fallback) {
        if (sec == null || !sec.contains(key)) return fallback;
        return sec.getStringList(key);
    }

    @NotNull
    private static String nonBlankOr(@Nullable String value, @NotNull String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }
}
