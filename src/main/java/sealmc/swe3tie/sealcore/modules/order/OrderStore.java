package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.core.storage.WriteChain;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.DeliveredStack;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OfflineDeliveryNotification;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * In-memory cached, SQL-backed persistence layer for buy orders, unclaimed delivered stacks,
 * and offline delivery notifications.
 */
public final class OrderStore {

    private final StorageService storage;
    private final Logger logger;
    private final OrderSchema schema;
    private final Object writeLock = new Object();
    private final Map<String, BuyOrder> ordersById = new ConcurrentHashMap<>();
    private final Map<String, CopyOnWriteArrayList<DeliveredStack>> deliveriesByOrderId = new ConcurrentHashMap<>();
    private final WriteChain writeChain;

    public OrderStore(@NotNull StorageService storage, @NotNull Logger logger) {
        this.storage = storage;
        this.logger = logger;
        this.schema = new OrderSchema(storage);
        this.writeChain = new WriteChain(logger, "Order");
    }

    public void loadAllSync() {
        try {
            List<BuyOrder> orders = this.storage.query(this.schema::queryAllOrders).join();
            List<DeliveredStack> deliveries = this.storage.query(this.schema::queryAllDeliveries).join();
            synchronized (this.writeLock) {
                this.ordersById.clear();
                this.deliveriesByOrderId.clear();
                for (BuyOrder order : orders) {
                    this.ordersById.put(order.id(), order);
                }
                deliveries.sort(Comparator.comparingLong(DeliveredStack::deliveredAt).thenComparing(DeliveredStack::id));
                for (DeliveredStack stack : deliveries) {
                    this.deliveriesByOrderId
                        .computeIfAbsent(stack.orderId(), ignored -> new CopyOnWriteArrayList<>())
                        .add(stack);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load orders from storage", e);
        }
    }

    /**
     * Blocks until every queued order write has finished, including writes enqueued by the
     * completion callbacks of earlier writes. Only call this from shutdown.
     */
    public void flushSync(long timeoutSeconds) {
        long timeoutMillis = TimeUnit.SECONDS.toMillis(Math.max(1L, timeoutSeconds));
        if (!this.writeChain.drain(timeoutMillis)) {
            this.logger.warning("Timed out flushing order storage writes after " + timeoutSeconds + "s");
        }
    }

    public void clearCache() {
        synchronized (this.writeLock) {
            this.ordersById.clear();
            this.deliveriesByOrderId.clear();
        }
    }

    @NotNull
    public List<BuyOrder> allOrders() {
        return List.copyOf(this.ordersById.values());
    }

    @Nullable
    public BuyOrder findById(@NotNull String id) {
        return this.ordersById.get(id);
    }

    public int countOrdersByOwner(@NotNull UUID ownerUuid) {
        int count = 0;
        for (BuyOrder order : this.ordersById.values()) {
            if (order.ownerUuid().equals(ownerUuid)) {
                count++;
            }
        }
        return count;
    }

    @NotNull
    public List<BuyOrder> ordersByOwner(@NotNull UUID ownerUuid) {
        List<BuyOrder> out = new ArrayList<>();
        for (BuyOrder order : this.ordersById.values()) {
            if (order.ownerUuid().equals(ownerUuid)) {
                out.add(order);
            }
        }
        out.sort(OrderSort.NEWEST.comparator());
        return out;
    }

    @NotNull
    public List<DeliveredStack> deliveries(@NotNull String orderId) {
        CopyOnWriteArrayList<DeliveredStack> list = this.deliveriesByOrderId.get(orderId);
        return list == null ? List.of() : List.copyOf(list);
    }

    public int countUnclaimedStacks(@NotNull String orderId) {
        CopyOnWriteArrayList<DeliveredStack> list = this.deliveriesByOrderId.get(orderId);
        return list == null ? 0 : list.size();
    }

    public int countUnclaimedStacksByOwner(@NotNull UUID ownerUuid) {
        int total = 0;
        for (BuyOrder order : this.ordersById.values()) {
            if (order.ownerUuid().equals(ownerUuid)) {
                total += this.countUnclaimedStacks(order.id());
            }
        }
        return total;
    }

    @Nullable
    public DeliveredStack findDelivery(@NotNull String orderId, @NotNull String deliveryId) {
        CopyOnWriteArrayList<DeliveredStack> list = this.deliveriesByOrderId.get(orderId);
        if (list == null) return null;
        for (DeliveredStack stack : list) {
            if (stack.id().equals(deliveryId)) return stack;
        }
        return null;
    }

    public void addOrder(@NotNull BuyOrder order) {
        this.ordersById.put(order.id(), order);
        this.enqueueWrite(conn -> this.schema.insertOrder(conn, order));
    }

    @NotNull
    public CompletableFuture<Void> recordDelivery(
        @NotNull BuyOrder previousOrder,
        @NotNull BuyOrder updatedOrder,
        @NotNull List<DeliveredStack> newStacks,
        @Nullable OfflineDeliveryNotification offlineNotification
    ) {
        this.ordersById.put(updatedOrder.id(), updatedOrder);
        if (!newStacks.isEmpty()) {
            this.deliveriesByOrderId
                .computeIfAbsent(updatedOrder.id(), ignored -> new CopyOnWriteArrayList<>())
                .addAll(newStacks);
        }

        CompletableFuture<Void> future = this.enqueueWrite(conn ->
            this.schema.applyDelivery(conn, updatedOrder, newStacks, offlineNotification));

        future.exceptionally(err -> {
            this.ordersById.replace(updatedOrder.id(), updatedOrder, previousOrder);
            if (!newStacks.isEmpty()) {
                CopyOnWriteArrayList<DeliveredStack> list = this.deliveriesByOrderId.get(updatedOrder.id());
                if (list != null) {
                    list.removeAll(newStacks);
                    if (list.isEmpty()) {
                        this.deliveriesByOrderId.remove(updatedOrder.id(), list);
                    }
                }
            }
            return null;
        });
        return future;
    }

    @Nullable
    public DeliveredStack removeDelivery(@NotNull String orderId, @NotNull String deliveryId) {
        CopyOnWriteArrayList<DeliveredStack> list = this.deliveriesByOrderId.get(orderId);
        if (list == null) return null;
        for (DeliveredStack stack : list) {
            if (stack.id().equals(deliveryId)) {
                if (list.remove(stack)) {
                    if (list.isEmpty()) {
                        this.deliveriesByOrderId.remove(orderId, list);
                    }
                    this.enqueueWrite(conn -> this.schema.deleteDelivery(conn, deliveryId));
                    return stack;
                }
                return null;
            }
        }
        return null;
    }

    public boolean replaceDelivery(@NotNull String orderId, @NotNull DeliveredStack oldStack, @NotNull DeliveredStack updated) {
        CopyOnWriteArrayList<DeliveredStack> list = this.deliveriesByOrderId.get(orderId);
        if (list == null) return false;
        int idx = -1;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).id().equals(oldStack.id())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) return false;
        list.set(idx, updated);
        this.enqueueWrite(conn -> this.schema.updateDelivery(conn, updated));
        return true;
    }

    @Nullable
    public BuyOrder deleteOrder(@NotNull String orderId) {
        BuyOrder removed = this.ordersById.remove(orderId);
        CopyOnWriteArrayList<DeliveredStack> removedDeliveries = this.deliveriesByOrderId.remove(orderId);
        if (removed == null) return null;

        this.enqueueDeleteOrder(orderId, removed, removedDeliveries);
        return removed;
    }

    @NotNull
    public CompletableFuture<BuyOrder> deleteOrderAsync(@NotNull String orderId) {
        BuyOrder removed = this.ordersById.remove(orderId);
        CopyOnWriteArrayList<DeliveredStack> removedDeliveries = this.deliveriesByOrderId.remove(orderId);
        if (removed == null) {
            return CompletableFuture.completedFuture(null);
        }
        return this.enqueueDeleteOrder(orderId, removed, removedDeliveries)
            .thenApply(ignored -> removed);
    }

    @NotNull
    private CompletableFuture<Void> enqueueDeleteOrder(
        @NotNull String orderId,
        @NotNull BuyOrder removed,
        @Nullable CopyOnWriteArrayList<DeliveredStack> removedDeliveries
    ) {
        CompletableFuture<Void> future = this.enqueueWrite(conn -> this.schema.deleteOrder(conn, orderId));
        future.exceptionally(err -> {
            this.ordersById.putIfAbsent(orderId, removed);
            if (removedDeliveries != null && !removedDeliveries.isEmpty()) {
                this.deliveriesByOrderId.putIfAbsent(orderId, removedDeliveries);
            }
            return null;
        });
        return future;
    }

    @NotNull
    public CompletableFuture<List<OfflineDeliveryNotification>> loadOfflineNotifications(@NotNull UUID ownerUuid) {
        return this.storage.query(conn -> this.schema.loadOfflineNotifications(conn, ownerUuid));
    }

    public void deleteNotificationsUpTo(@NotNull UUID ownerUuid, long maxId) {
        this.enqueueWrite(conn -> this.schema.deleteNotificationsUpTo(conn, ownerUuid, maxId));
    }

    @NotNull
    private CompletableFuture<Void> enqueueWrite(@NotNull StorageService.SqlConsumer<Connection> task) {
        return this.writeChain.enqueue(() -> this.storage.execute(task));
    }
}
