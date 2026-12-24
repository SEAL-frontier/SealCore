package sealmc.swe3tie.sealcore.modules.stats;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.economy.util.MoneyFormat;

import java.util.Locale;

/**
 * Sections shown in {@code /stats} and {@code /leaderboard}.
 */
public enum StatsSection {
    MONEY("money", Material.EMERALD, "<#9CC0D9>ᴍᴏɴᴇʏ", "<green>${VALUE}", ValueType.MONEY),
    SHARDS("shards", Material.AMETHYST_SHARD, "<#9CC0D9>ѕʜᴀʀᴅѕ", "<dark_purple>{VALUE}⭐", ValueType.SHARDS),
    KILLS("kills", Material.DIAMOND_SWORD, "<#9CC0D9>ɢɪếᴛ ɴɢườɪ ᴄʜơɪ", "<gray>{VALUE}", ValueType.COUNT),
    DEATHS("deaths", Material.SKELETON_SKULL, "<#9CC0D9>ᴄʜếᴛ", "<gray>{VALUE}", ValueType.COUNT),
    PLAYTIME("playtime", Material.CLOCK, "<#9CC0D9>ᴛʜờɪ ɢɪᴀɴ ᴄʜơɪ", "<gray>{VALUE}", ValueType.PLAYTIME),
    SPENT("spent", Material.GOLD_NUGGET, "<#9CC0D9>ᴛổɴɢ ᴛɪềɴ ᴛɪêᴜ", "<green>${VALUE}", ValueType.MONEY),
    SOLD("sold", Material.IRON_NUGGET, "<#9CC0D9>ᴛổɴɢ ᴛɪềɴ ʙáɴ", "<green>${VALUE}", ValueType.MONEY);

    public enum ValueType {
        MONEY,
        SHARDS,
        COUNT,
        PLAYTIME
    }

    private final String id;
    private final Material defaultMaterial;
    private final String defaultName;
    private final String defaultValueFormat;
    private final ValueType valueType;

    StatsSection(
        @NotNull String id,
        @NotNull Material defaultMaterial,
        @NotNull String defaultName,
        @NotNull String defaultValueFormat,
        @NotNull ValueType valueType
    ) {
        this.id = id;
        this.defaultMaterial = defaultMaterial;
        this.defaultName = defaultName;
        this.defaultValueFormat = defaultValueFormat;
        this.valueType = valueType;
    }

    @NotNull
    public String id() {
        return this.id;
    }

    @NotNull
    public Material defaultMaterial() {
        return this.defaultMaterial;
    }

    @NotNull
    public String defaultName() {
        return this.defaultName;
    }

    @NotNull
    public String defaultValueFormat() {
        return this.defaultValueFormat;
    }

    @NotNull
    public ValueType valueType() {
        return this.valueType;
    }

    /** Formats a raw numeric value for display (money/shards compact, counts grouped, playtime as {@code Xd Yh Zm}). */
    @NotNull
    public String formatRaw(double rawValue) {
        double safe = Double.isFinite(rawValue) ? Math.max(0D, rawValue) : 0D;
        return switch (this.valueType) {
            case MONEY, SHARDS -> MoneyFormat.formatCompact(safe);
            case COUNT -> MoneyFormat.formatStandard(Math.floor(safe));
            case PLAYTIME -> StatsTimeFormat.formatPlaytimeTicks((long) Math.floor(safe));
        };
    }

    /** Applies the section's color/symbol wrapper around a formatted value string. */
    @NotNull
    public String formatColored(double rawValue, @Nullable String templateOverride) {
        String formatted = this.formatRaw(rawValue);
        String template = (templateOverride == null || templateOverride.isBlank())
            ? this.defaultValueFormat
            : templateOverride;
        return template.replace("{VALUE}", formatted);
    }

    @Nullable
    public static StatsSection fromToken(@Nullable String token) {
        if (token == null || token.isBlank()) return null;
        return switch (token.trim().toLowerCase(Locale.ROOT)) {
            case "money", "bal", "balance", "tien" -> MONEY;
            case "shards", "shard" -> SHARDS;
            case "kills", "kill", "giet" -> KILLS;
            case "deaths", "death", "chet" -> DEATHS;
            case "playtime", "play_time", "play-time", "time", "thoigianchoi" -> PLAYTIME;
            case "spent", "money_spent", "money-spent", "total_spent", "total-spent", "tieu" -> SPENT;
            case "sold", "total_sold", "total-sold", "ban" -> SOLD;
            default -> null;
        };
    }
}
