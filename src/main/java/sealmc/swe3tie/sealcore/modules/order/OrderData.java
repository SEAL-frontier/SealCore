package sealmc.swe3tie.sealcore.modules.order;

import org.bukkit.Material;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Immutable domain records and mutable draft session state for the {@code order} module.
 */
public final class OrderData {

    private OrderData() {
    }

    public record BuyOrder(
        @NotNull String id,
        @NotNull UUID ownerUuid,
        @NotNull String ownerName,
        @NotNull String materialName,
        @NotNull Map<String, Integer> enchantments,
        @NotNull String itemDisplayName,
        @NotNull String searchText,
        @NotNull String categoryId,
        int amount,
        int deliveredAmount,
        double pricePerItem,
        double paidAmount,
        long createdAt,
        long expireAt
    ) {
        public BuyOrder {
            enchantments = OrderEnchantmentCodec.normalize(enchantments);
        }

        public int remainingAmount() {
            return Math.max(0, this.amount - this.deliveredAmount);
        }

        public double orderedMoney() {
            return this.amount * this.pricePerItem;
        }

        public double unspentMoney() {
            return Math.max(0D, this.orderedMoney() - this.paidAmount);
        }

        public boolean isFulfilled() {
            return this.deliveredAmount >= this.amount;
        }

        public boolean isExpired(long nowMillis) {
            return nowMillis >= this.expireAt;
        }

        public boolean isActivePublic(long nowMillis) {
            return !this.isFulfilled() && !this.isExpired(nowMillis);
        }

        @NotNull
        public BuyOrder withDelivery(int addedAmount, double addedPaid) {
            int nextDelivered = Math.min(this.amount, this.deliveredAmount + addedAmount);
            double nextPaid = Math.min(this.orderedMoney(), this.paidAmount + addedPaid);
            return new BuyOrder(
                this.id,
                this.ownerUuid,
                this.ownerName,
                this.materialName,
                this.enchantments,
                this.itemDisplayName,
                this.searchText,
                this.categoryId,
                this.amount,
                nextDelivered,
                this.pricePerItem,
                nextPaid,
                this.createdAt,
                this.expireAt
            );
        }
    }

    public record DeliveredStack(
        @NotNull String id,
        @NotNull String orderId,
        byte @NotNull [] itemBytes,
        int amount,
        long deliveredAt
    ) {
        public DeliveredStack {
            itemBytes = itemBytes.clone();
        }

        @Override
        public byte @NotNull [] itemBytes() {
            return this.itemBytes.clone();
        }
    }

    public record OfflineDeliveryNotification(
        long id,
        @NotNull UUID ownerUuid,
        @NotNull String delivererName,
        @NotNull String itemLabel,
        int amount,
        double paid,
        long deliveredAt
    ) {
    }

    public static final class OrderDraft {
        private Material material = Material.STONE;
        private Map<String, Integer> enchantments = Map.of();
        private int amount = 1;
        private double pricePerItem = 1.0D;

        @NotNull
        public Material material() {
            return this.material;
        }

        public void setMaterial(@NotNull Material material) {
            this.material = material;
        }

        @NotNull
        public Map<String, Integer> enchantments() {
            return this.enchantments;
        }

        public void setEnchantments(@NotNull Map<String, Integer> enchantments) {
            this.enchantments = OrderEnchantmentCodec.normalize(enchantments);
        }

        @NotNull
        public Map<String, Integer> mutableEnchantmentsCopy() {
            return new TreeMap<>(this.enchantments);
        }

        public int amount() {
            return this.amount;
        }

        public void setAmount(int amount) {
            this.amount = Math.max(1, amount);
        }

        public double pricePerItem() {
            return this.pricePerItem;
        }

        public void setPricePerItem(double pricePerItem) {
            this.pricePerItem = Math.max(0.01D, pricePerItem);
        }

        public double totalCost() {
            return this.amount * this.pricePerItem;
        }

        public void reset(double minPrice) {
            this.material = Material.STONE;
            this.enchantments = Map.of();
            this.amount = 1;
            this.pricePerItem = Math.max(0.01D, minPrice);
        }
    }
}
