package sealmc.swe3tie.sealcore.modules.auction;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.economy.SellCategory;

import java.util.Locale;

/**
 * Filter categories for {@code /ah}, reusing all {@link SellCategory} buckets plus {@link #ALL} and {@link #OTHER}.
 */
public enum AuctionCategory {
    ALL("all", "Tất cả", null),
    CROPS("crops", "Cây trồng", SellCategory.CROPS),
    ORES("ores", "Khoáng sản", SellCategory.ORES),
    MOBS("mobs", "Sinh vật", SellCategory.MOBS),
    NATURAL("natural", "Tự nhiên", SellCategory.NATURAL),
    TOOLS("tools", "Giáp và công cụ", SellCategory.TOOLS),
    FISH("fish", "Cá", SellCategory.FISH),
    BOOKS("books", "Sách và sách phù phép", SellCategory.BOOKS),
    POTIONS("potions", "Thuốc", SellCategory.POTIONS),
    BLOCKS("blocks", "Khối", SellCategory.BLOCKS),
    OTHER("other", "Khác", null);

    private final String id;
    private final String defaultLabel;
    @Nullable
    private final SellCategory sellCategory;

    AuctionCategory(@NotNull String id, @NotNull String defaultLabel, @Nullable SellCategory sellCategory) {
        this.id = id;
        this.defaultLabel = defaultLabel;
        this.sellCategory = sellCategory;
    }

    @NotNull
    public String id() {
        return this.id;
    }

    @NotNull
    public String defaultLabel() {
        return this.defaultLabel;
    }

    @Nullable
    public SellCategory sellCategory() {
        return this.sellCategory;
    }

    @NotNull
    public AuctionCategory next() {
        AuctionCategory[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }

    @NotNull
    public AuctionCategory previous() {
        AuctionCategory[] vals = values();
        return vals[(this.ordinal() - 1 + vals.length) % vals.length];
    }

    public boolean matches(@Nullable String categoryId) {
        if (this == ALL) return true;
        String normalized = normalizeId(categoryId);
        return this.id.equals(normalized);
    }

    @NotNull
    public static String normalizeId(@Nullable String categoryId) {
        if (categoryId == null || categoryId.isBlank()) return OTHER.id;
        AuctionCategory resolved = fromId(categoryId);
        return resolved == null || resolved == ALL ? OTHER.id : resolved.id;
    }

    @NotNull
    public static AuctionCategory fromSellCategory(@Nullable SellCategory category) {
        if (category == null) return OTHER;
        for (AuctionCategory candidate : values()) {
            if (candidate.sellCategory == category) {
                return candidate;
            }
        }
        return OTHER;
    }

    @Nullable
    public static AuctionCategory fromId(@Nullable String id) {
        if (id == null) return null;
        String normalized = id.trim().toLowerCase(Locale.ROOT);
        for (AuctionCategory candidate : values()) {
            if (candidate.id.equals(normalized)) {
                return candidate;
            }
        }
        return null;
    }
}
