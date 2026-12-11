package sealmc.swe3tie.sealcore.modules.auction;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;

import java.util.Comparator;
import java.util.Locale;

/**
 * Sorting options for {@code /ah} listings.
 */
public enum AuctionSort {
    NEWEST(
        "newest",
        "Mới nhất",
        Comparator.comparingLong(AuctionListing::createdAt).reversed()
            .thenComparing(AuctionListing::id)
    ),
    OLDEST(
        "oldest",
        "Cũ nhất",
        Comparator.comparingLong(AuctionListing::createdAt)
            .thenComparing(AuctionListing::id)
    ),
    PRICE_ASC(
        "price-asc",
        "Giá thấp nhất",
        Comparator.comparingDouble(AuctionListing::price)
            .thenComparing(Comparator.comparingLong(AuctionListing::createdAt).reversed())
            .thenComparing(AuctionListing::id)
    ),
    PRICE_DESC(
        "price-desc",
        "Giá cao nhất",
        Comparator.comparingDouble(AuctionListing::price).reversed()
            .thenComparing(Comparator.comparingLong(AuctionListing::createdAt).reversed())
            .thenComparing(AuctionListing::id)
    );

    private final String key;
    private final String defaultLabel;
    private final Comparator<AuctionListing> comparator;

    AuctionSort(@NotNull String key, @NotNull String defaultLabel, @NotNull Comparator<AuctionListing> comparator) {
        this.key = key;
        this.defaultLabel = defaultLabel;
        this.comparator = comparator;
    }

    @NotNull
    public String key() {
        return this.key;
    }

    @NotNull
    public String defaultLabel() {
        return this.defaultLabel;
    }

    @NotNull
    public Comparator<AuctionListing> comparator() {
        return this.comparator;
    }

    @NotNull
    public AuctionSort next() {
        AuctionSort[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }

    @NotNull
    public AuctionSort previous() {
        AuctionSort[] vals = values();
        return vals[(this.ordinal() - 1 + vals.length) % vals.length];
    }

    @Nullable
    public static AuctionSort fromKey(@Nullable String key) {
        if (key == null) return null;
        String normalized = key.trim().toLowerCase(Locale.ROOT);
        for (AuctionSort sort : values()) {
            if (sort.key.equals(normalized)) {
                return sort;
            }
        }
        return null;
    }
}
