package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;

import java.util.Comparator;

/**
 * Sorting modes for the main {@code /order} GUI.
 */
public enum OrderSort {
    NEWEST("newest", "Mới nhất", Comparator.comparingLong(BuyOrder::createdAt).reversed()
        .thenComparing(BuyOrder::id)),
    OLDEST("oldest", "Cũ nhất", Comparator.comparingLong(BuyOrder::createdAt)
        .thenComparing(BuyOrder::id)),
    HIGHEST_PRICE_PER_ITEM("highest-price", "Giá cao nhất mỗi món",
        Comparator.comparingDouble(BuyOrder::pricePerItem).reversed()
            .thenComparing(Comparator.comparingLong(BuyOrder::createdAt).reversed())
            .thenComparing(BuyOrder::id));

    private final String id;
    private final String defaultLabel;
    private final Comparator<BuyOrder> comparator;

    OrderSort(@NotNull String id, @NotNull String defaultLabel, @NotNull Comparator<BuyOrder> comparator) {
        this.id = id;
        this.defaultLabel = defaultLabel;
        this.comparator = comparator;
    }

    @NotNull
    public String id() {
        return this.id;
    }

    @NotNull
    public String defaultLabel() {
        return this.defaultLabel;
    }

    @NotNull
    public Comparator<BuyOrder> comparator() {
        return this.comparator;
    }

    @NotNull
    public OrderSort next() {
        OrderSort[] vals = values();
        return vals[(this.ordinal() + 1) % vals.length];
    }

    @NotNull
    public OrderSort previous() {
        OrderSort[] vals = values();
        return vals[(this.ordinal() - 1 + vals.length) % vals.length];
    }
}
