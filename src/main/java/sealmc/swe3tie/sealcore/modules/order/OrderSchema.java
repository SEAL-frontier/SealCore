package sealmc.swe3tie.sealcore.modules.order;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.modules.order.OrderData.BuyOrder;
import sealmc.swe3tie.sealcore.modules.order.OrderData.DeliveredStack;
import sealmc.swe3tie.sealcore.modules.order.OrderData.OfflineDeliveryNotification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** SQL statements and transactions for the order tables. */
final class OrderSchema {

    private final StorageService storage;

    OrderSchema(@NotNull StorageService storage) {
        this.storage = storage;
    }

    static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("order", List.of(
            new StorageService.Migration(1, (connection, stSvc) -> {
                String ordersTable = stSvc.table("orders");
                String deliveriesTable = stSvc.table("order_deliveries");
                String notificationsTable = stSvc.table("order_notifications");
                boolean mysql = stSvc.dialect() == StorageService.Dialect.MYSQL;
                String autoIdCol = mysql
                    ? "id BIGINT AUTO_INCREMENT PRIMARY KEY"
                    : "id INTEGER PRIMARY KEY AUTOINCREMENT";
                String blobType = mysql ? "MEDIUMBLOB NOT NULL" : "BLOB NOT NULL";

                try (Statement st = connection.createStatement()) {
                    String ordersIndex = mysql
                        ? ", KEY idx_orders_owner (owner_uuid), KEY idx_orders_expire (expire_at)"
                        : "";
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + ordersTable + " ("
                        + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "owner_uuid VARCHAR(36) NOT NULL, "
                        + "owner_name VARCHAR(32) NOT NULL, "
                        + "material VARCHAR(64) NOT NULL, "
                        + "enchantments TEXT NOT NULL, "
                        + "item_name TEXT NOT NULL, "
                        + "search_text TEXT NOT NULL, "
                        + "category VARCHAR(32) NOT NULL, "
                        + "amount INT NOT NULL, "
                        + "delivered_amount INT NOT NULL, "
                        + "price_per_item DOUBLE NOT NULL, "
                        + "paid_amount DOUBLE NOT NULL, "
                        + "created_at BIGINT NOT NULL, "
                        + "expire_at BIGINT NOT NULL"
                        + ordersIndex + ")");

                    String deliveriesIndex = mysql
                        ? ", KEY idx_order_del_order (order_id)"
                        : "";
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + deliveriesTable + " ("
                        + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "order_id VARCHAR(36) NOT NULL, "
                        + "item_bytes " + blobType + ", "
                        + "amount INT NOT NULL, "
                        + "delivered_at BIGINT NOT NULL"
                        + deliveriesIndex + ")");

                    String notifyIndex = mysql
                        ? ", KEY idx_order_notify_owner (owner_uuid, id)"
                        : "";
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + notificationsTable + " ("
                        + autoIdCol + ", "
                        + "owner_uuid VARCHAR(36) NOT NULL, "
                        + "deliverer_name VARCHAR(32) NOT NULL, "
                        + "item_label TEXT NOT NULL, "
                        + "amount INT NOT NULL, "
                        + "paid DOUBLE NOT NULL, "
                        + "delivered_at BIGINT NOT NULL"
                        + notifyIndex + ")");

                    if (!mysql) {
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_orders_owner")
                            + " ON " + ordersTable + " (owner_uuid)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_orders_expire")
                            + " ON " + ordersTable + " (expire_at)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_order_del_order")
                            + " ON " + deliveriesTable + " (order_id)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_order_notify_owner")
                            + " ON " + notificationsTable + " (owner_uuid, id)");
                    }
                }
            }),
            new StorageService.Migration(2, (connection, stSvc) -> {
                if (stSvc.dialect() != StorageService.Dialect.MYSQL) {
                    return;
                }
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("ALTER TABLE " + stSvc.table("orders")
                        + " MODIFY item_name TEXT NOT NULL, MODIFY search_text TEXT NOT NULL");
                    st.executeUpdate("ALTER TABLE " + stSvc.table("order_notifications")
                        + " MODIFY item_label TEXT NOT NULL");
                }
            })
        ));
    }

    @NotNull
    List<BuyOrder> queryAllOrders(@NotNull Connection conn) throws SQLException {
        String sql = "SELECT id, owner_uuid, owner_name, material, enchantments, item_name, search_text, "
            + "category, amount, delivered_amount, price_per_item, paid_amount, created_at, expire_at FROM "
            + this.storage.table("orders");
        List<BuyOrder> out = new ArrayList<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                out.add(new BuyOrder(
                    rs.getString("id"),
                    UUID.fromString(rs.getString("owner_uuid")),
                    rs.getString("owner_name"),
                    rs.getString("material"),
                    OrderEnchantmentCodec.decode(rs.getString("enchantments")),
                    rs.getString("item_name"),
                    rs.getString("search_text"),
                    rs.getString("category"),
                    rs.getInt("amount"),
                    rs.getInt("delivered_amount"),
                    rs.getDouble("price_per_item"),
                    rs.getDouble("paid_amount"),
                    rs.getLong("created_at"),
                    rs.getLong("expire_at")
                ));
            }
        }
        return out;
    }

    @NotNull
    List<DeliveredStack> queryAllDeliveries(@NotNull Connection conn) throws SQLException {
        String sql = "SELECT id, order_id, item_bytes, amount, delivered_at FROM "
            + this.storage.table("order_deliveries");
        List<DeliveredStack> out = new ArrayList<>();
        try (Statement st = conn.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                out.add(new DeliveredStack(
                    rs.getString("id"),
                    rs.getString("order_id"),
                    rs.getBytes("item_bytes"),
                    rs.getInt("amount"),
                    rs.getLong("delivered_at")
                ));
            }
        }
        return out;
    }

    void insertOrder(@NotNull Connection conn, @NotNull BuyOrder order) throws SQLException {
        String sql = "INSERT INTO " + this.storage.table("orders")
            + " (id, owner_uuid, owner_name, material, enchantments, item_name, search_text, "
            + "category, amount, delivered_amount, price_per_item, paid_amount, created_at, expire_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, order.id());
            ps.setString(2, order.ownerUuid().toString());
            ps.setString(3, order.ownerName());
            ps.setString(4, order.materialName());
            ps.setString(5, OrderEnchantmentCodec.encode(order.enchantments()));
            ps.setString(6, order.itemDisplayName());
            ps.setString(7, order.searchText());
            ps.setString(8, order.categoryId());
            ps.setInt(9, order.amount());
            ps.setInt(10, order.deliveredAmount());
            ps.setDouble(11, order.pricePerItem());
            ps.setDouble(12, order.paidAmount());
            ps.setLong(13, order.createdAt());
            ps.setLong(14, order.expireAt());
            ps.executeUpdate();
        }
    }

    void applyDelivery(
        @NotNull Connection conn,
        @NotNull BuyOrder updatedOrder,
        @NotNull List<DeliveredStack> newStacks,
        @Nullable OfflineDeliveryNotification offlineNotification
    ) throws SQLException {
        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE " + this.storage.table("orders")
                    + " SET delivered_amount = ?, paid_amount = ? WHERE id = ?")) {
                ps.setInt(1, updatedOrder.deliveredAmount());
                ps.setDouble(2, updatedOrder.paidAmount());
                ps.setString(3, updatedOrder.id());
                int affected = ps.executeUpdate();
                if (affected != 1) {
                    throw new SQLException("Expected 1 order row updated for delivery " + updatedOrder.id() + ", got " + affected);
                }
            }

            if (!newStacks.isEmpty()) {
                String insertDel = "INSERT INTO " + this.storage.table("order_deliveries")
                    + " (id, order_id, item_bytes, amount, delivered_at) VALUES (?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(insertDel)) {
                    for (DeliveredStack stack : newStacks) {
                        ps.setString(1, stack.id());
                        ps.setString(2, stack.orderId());
                        ps.setBytes(3, stack.itemBytes());
                        ps.setInt(4, stack.amount());
                        ps.setLong(5, stack.deliveredAt());
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }
            }

            if (offlineNotification != null) {
                String notifySql = "INSERT INTO " + this.storage.table("order_notifications")
                    + " (owner_uuid, deliverer_name, item_label, amount, paid, delivered_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?)";
                try (PreparedStatement ps = conn.prepareStatement(notifySql)) {
                    ps.setString(1, offlineNotification.ownerUuid().toString());
                    ps.setString(2, offlineNotification.delivererName());
                    ps.setString(3, offlineNotification.itemLabel());
                    ps.setInt(4, offlineNotification.amount());
                    ps.setDouble(5, offlineNotification.paid());
                    ps.setLong(6, offlineNotification.deliveredAt());
                    ps.executeUpdate();
                }
            }
            conn.commit();
        } catch (SQLException e) {
            try {
                conn.rollback();
            } catch (SQLException rollbackErr) {
                e.addSuppressed(rollbackErr);
            }
            throw e;
        } finally {
            try {
                conn.setAutoCommit(previousAutoCommit);
            } catch (SQLException ignored) {
                // Do not mask primary exception
            }
        }
    }

    void deleteDelivery(@NotNull Connection conn, @NotNull String deliveryId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
            "DELETE FROM " + this.storage.table("order_deliveries") + " WHERE id = ?")) {
            ps.setString(1, deliveryId);
            ps.executeUpdate();
        }
    }

    void updateDelivery(@NotNull Connection conn, @NotNull DeliveredStack updated) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
            "UPDATE " + this.storage.table("order_deliveries")
                + " SET item_bytes = ?, amount = ? WHERE id = ?")) {
            ps.setBytes(1, updated.itemBytes());
            ps.setInt(2, updated.amount());
            ps.setString(3, updated.id());
            ps.executeUpdate();
        }
    }

    void deleteOrder(@NotNull Connection conn, @NotNull String orderId) throws SQLException {
        boolean previousAutoCommit = conn.getAutoCommit();
        conn.setAutoCommit(false);
        try {
            try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM " + this.storage.table("order_deliveries") + " WHERE order_id = ?")) {
                ps.setString(1, orderId);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement(
                "DELETE FROM " + this.storage.table("orders") + " WHERE id = ?")) {
                ps.setString(1, orderId);
                ps.executeUpdate();
            }
            conn.commit();
        } catch (SQLException e) {
            try {
                conn.rollback();
            } catch (SQLException rollbackErr) {
                e.addSuppressed(rollbackErr);
            }
            throw e;
        } finally {
            try {
                conn.setAutoCommit(previousAutoCommit);
            } catch (SQLException ignored) {
                // Do not mask primary exception
            }
        }
    }

    @NotNull
    List<OfflineDeliveryNotification> loadOfflineNotifications(@NotNull Connection conn, @NotNull UUID ownerUuid) throws SQLException {
        String sql = "SELECT id, owner_uuid, deliverer_name, item_label, amount, paid, delivered_at FROM "
            + this.storage.table("order_notifications")
            + " WHERE owner_uuid = ? ORDER BY id ASC";
        List<OfflineDeliveryNotification> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ownerUuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new OfflineDeliveryNotification(
                        rs.getLong("id"),
                        UUID.fromString(rs.getString("owner_uuid")),
                        rs.getString("deliverer_name"),
                        rs.getString("item_label"),
                        rs.getInt("amount"),
                        rs.getDouble("paid"),
                        rs.getLong("delivered_at")
                    ));
                }
            }
        }
        return out;
    }

    void deleteNotificationsUpTo(@NotNull Connection conn, @NotNull UUID ownerUuid, long maxId) throws SQLException {
        String sql = "DELETE FROM " + this.storage.table("order_notifications")
            + " WHERE owner_uuid = ? AND id <= ?";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ownerUuid.toString());
            ps.setLong(2, maxId);
            ps.executeUpdate();
        }
    }
}
