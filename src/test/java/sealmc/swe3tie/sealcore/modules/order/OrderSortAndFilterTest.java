package sealmc.swe3tie.sealcore.modules.order;

import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OrderSortAndFilterTest {

    private static BuyOrder order(
        String id,
        String owner,
        String category,
        String search,
        int amount,
        int delivered,
        double pricePerItem,
        long createdAt,
        long expireAt
    ) {
        return new BuyOrder(
            id,
            UUID.randomUUID(),
            owner,
            "DIAMOND",
            Map.of(),
            "Diamond",
            search,
            category,
            amount,
            delivered,
            pricePerItem,
            delivered * pricePerItem,
            createdAt,
            expireAt
        );
    }

    @Test
    void filtersExpiredAndFulfilledOrdersOutOfPublicView() {
        long now = 10_000L;
        List<BuyOrder> all = List.of(
            order("active", "Alice", "ores", "diamond alice", 10, 2, 50D, 1_000L, 20_000L),
            order("expired", "Bob", "ores", "diamond bob", 10, 0, 100D, 2_000L, 9_999L),
            order("fulfilled", "Carol", "ores", "diamond carol", 10, 10, 200D, 3_000L, 20_000L)
        );

        List<BuyOrder> result = OrderService.filterAndSort(all, OrderCategory.ALL, OrderSort.NEWEST, "", now);
        assertEquals(List.of("active"), result.stream().map(BuyOrder::id).toList());
    }

    @Test
    void sortsAndFiltersByCategoryAndSearch() {
        long now = 1_000L;
        List<BuyOrder> all = List.of(
            order("o1", "Alice", "ores", "diamond alice", 64, 0, 100D, 100L, 50_000L),
            order("o2", "Bob", "ores", "emerald bob", 32, 0, 500D, 200L, 50_000L),
            order("o3", "Charlie", "crops", "wheat charlie", 128, 0, 1000D, 300L, 50_000L)
        );

        assertEquals(
            List.of("o3", "o2", "o1"),
            OrderService.filterAndSort(all, OrderCategory.ALL, OrderSort.NEWEST, "", now).stream().map(BuyOrder::id).toList()
        );
        assertEquals(
            List.of("o1", "o2", "o3"),
            OrderService.filterAndSort(all, OrderCategory.ALL, OrderSort.OLDEST, "", now).stream().map(BuyOrder::id).toList()
        );
        assertEquals(
            List.of("o3", "o2", "o1"),
            OrderService.filterAndSort(all, OrderCategory.ALL, OrderSort.HIGHEST_PRICE_PER_ITEM, "", now).stream().map(BuyOrder::id).toList()
        );
        assertEquals(
            List.of("o2", "o1"),
            OrderService.filterAndSort(all, OrderCategory.ORES, OrderSort.HIGHEST_PRICE_PER_ITEM, "", now).stream().map(BuyOrder::id).toList()
        );
        assertEquals(
            List.of("o2"),
            OrderService.filterAndSort(all, OrderCategory.ALL, OrderSort.NEWEST, "bob", now).stream().map(BuyOrder::id).toList()
        );
    }

    @Test
    void paginationSlicesSafely() {
        assertEquals(1, OrderService.totalPages(0, 45));
        assertEquals(1, OrderService.totalPages(45, 45));
        assertEquals(2, OrderService.totalPages(46, 45));
        assertEquals(List.of(4, 5), OrderService.pageSlice(List.of(1, 2, 3, 4, 5), 2, 3));
        assertEquals(List.of(4, 5), OrderService.pageSlice(List.of(1, 2, 3, 4, 5), 99, 3));
    }
}
