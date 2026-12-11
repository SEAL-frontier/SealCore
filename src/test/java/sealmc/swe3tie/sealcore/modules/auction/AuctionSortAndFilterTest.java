package sealmc.swe3tie.sealcore.modules.auction;

import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.economy.SellCategory;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AuctionSortAndFilterTest {

    private static AuctionListing listing(String id, String seller, String searchText, String category, double price, long createdAt, long expireAt) {
        return new AuctionListing(
            id,
            UUID.nameUUIDFromBytes(seller.getBytes()),
            seller,
            new byte[] {1},
            id,
            searchText,
            category,
            1,
            price,
            createdAt,
            expireAt
        );
    }

    @Test
    void filtersOutExpiredByCategoryAndSearchThenSortsCorrectly() {
        long now = 5_000L;
        AuctionListing diamond = listing("diamond", "Alice", "diamond alice", "ores", 500D, 100L, 10_000L);
        AuctionListing wheat = listing("wheat", "Bob", "wheat bob", "crops", 50D, 200L, 10_000L);
        AuctionListing elytra = listing("elytra", "Alice", "elytra alice", "other", 1_000D, 300L, 10_000L);
        AuctionListing expired = listing("expired", "Alice", "expired alice", "ores", 10D, 400L, 4_999L);

        List<AuctionListing> all = List.of(diamond, wheat, elytra, expired);

        // ALL + NEWEST excludes expired
        assertEquals(
            List.of("elytra", "wheat", "diamond"),
            AuctionService.filterAndSort(all, AuctionCategory.ALL, AuctionSort.NEWEST, "", now)
                .stream().map(AuctionListing::id).toList()
        );

        // ALL + OLDEST
        assertEquals(
            List.of("diamond", "wheat", "elytra"),
            AuctionService.filterAndSort(all, AuctionCategory.ALL, AuctionSort.OLDEST, "", now)
                .stream().map(AuctionListing::id).toList()
        );

        // ALL + PRICE_ASC
        assertEquals(
            List.of("wheat", "diamond", "elytra"),
            AuctionService.filterAndSort(all, AuctionCategory.ALL, AuctionSort.PRICE_ASC, "", now)
                .stream().map(AuctionListing::id).toList()
        );

        // ALL + PRICE_DESC
        assertEquals(
            List.of("elytra", "diamond", "wheat"),
            AuctionService.filterAndSort(all, AuctionCategory.ALL, AuctionSort.PRICE_DESC, "", now)
                .stream().map(AuctionListing::id).toList()
        );

        // ORES category filter
        assertEquals(
            List.of("diamond"),
            AuctionService.filterAndSort(all, AuctionCategory.ORES, AuctionSort.NEWEST, "", now)
                .stream().map(AuctionListing::id).toList()
        );

        // OTHER category filter
        assertEquals(
            List.of("elytra"),
            AuctionService.filterAndSort(all, AuctionCategory.OTHER, AuctionSort.NEWEST, "", now)
                .stream().map(AuctionListing::id).toList()
        );

        // Search filter by seller name
        assertEquals(
            List.of("elytra", "diamond"),
            AuctionService.filterAndSort(all, AuctionCategory.ALL, AuctionSort.NEWEST, "ALICE", now)
                .stream().map(AuctionListing::id).toList()
        );
    }

    @Test
    void mapsSellCategoryAndCyclesEnumOrders() {
        assertEquals(AuctionCategory.TOOLS, AuctionCategory.fromSellCategory(SellCategory.TOOLS));
        assertEquals(AuctionCategory.OTHER, AuctionCategory.fromSellCategory(null));
        assertEquals(AuctionCategory.CROPS, AuctionCategory.ALL.next());
        assertEquals(AuctionCategory.ALL, AuctionCategory.OTHER.next());
        assertEquals(AuctionSort.OLDEST, AuctionSort.NEWEST.next());
        assertEquals(AuctionSort.NEWEST, AuctionSort.PRICE_DESC.next());
    }
}
