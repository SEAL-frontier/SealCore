package sealmc.swe3tie.sealcore.modules.auction;

import org.jetbrains.annotations.NotNull;

import java.util.List;
import java.util.UUID;

/**
 * Immutable data models for auction listings, transaction history entries, and offline sale notifications.
 */
public final class AuctionData {

    private AuctionData() {
    }

    public record AuctionListing(
        @NotNull String id,
        @NotNull UUID sellerUuid,
        @NotNull String sellerName,
        byte @NotNull [] itemBytes,
        @NotNull String itemDisplayName,
        @NotNull String searchText,
        @NotNull String categoryId,
        int amount,
        double price,
        long createdAt,
        long expireAt
    ) {
        public AuctionListing {
            itemBytes = itemBytes.clone();
            categoryId = AuctionCategory.normalizeId(categoryId);
        }

        @Override
        public byte @NotNull [] itemBytes() {
            return this.itemBytes.clone();
        }

        public boolean isExpired(long nowMillis) {
            return nowMillis >= this.expireAt;
        }
    }

    public record AuctionHistoryEntry(
        long id,
        @NotNull UUID sellerUuid,
        @NotNull String sellerName,
        @NotNull UUID buyerUuid,
        @NotNull String buyerName,
        byte @NotNull [] itemBytes,
        @NotNull String itemDisplayName,
        int amount,
        double price,
        long soldAt
    ) {
        public AuctionHistoryEntry {
            itemBytes = itemBytes.clone();
        }

        @Override
        public byte @NotNull [] itemBytes() {
            return this.itemBytes.clone();
        }

        public boolean wasBoughtBy(@NotNull UUID playerId) {
            return this.buyerUuid.equals(playerId);
        }

        public boolean wasSoldBy(@NotNull UUID playerId) {
            return this.sellerUuid.equals(playerId);
        }
    }

    public record AuctionHistorySummary(
        @NotNull List<AuctionHistoryEntry> entries,
        double totalSpent,
        double totalEarned
    ) {
        public static final AuctionHistorySummary EMPTY = new AuctionHistorySummary(List.of(), 0D, 0D);

        public AuctionHistorySummary {
            entries = List.copyOf(entries);
        }
    }

    public record OfflineSaleNotification(
        long id,
        @NotNull UUID sellerUuid,
        @NotNull String buyerName,
        @NotNull String itemLabel,
        double price,
        long soldAt
    ) {
    }
}
