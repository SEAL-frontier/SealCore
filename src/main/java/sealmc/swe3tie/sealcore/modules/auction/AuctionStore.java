package sealmc.swe3tie.sealcore.modules.auction;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.storage.StorageService;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionHistoryEntry;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionHistorySummary;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.AuctionListing;
import sealmc.swe3tie.sealcore.modules.auction.AuctionData.OfflineSaleNotification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * In-memory cached, SQL-backed persistence layer for auction listings, transaction history,
 * and offline seller notifications.
 */
public final class AuctionStore {

    private final StorageService storage;
    private final Logger logger;
    private final Object writeLock = new Object();
    private final Map<String, AuctionListing> listingsById = new ConcurrentHashMap<>();
    private CompletableFuture<Void> writeChain = CompletableFuture.completedFuture(null);

    public AuctionStore(@NotNull StorageService storage, @NotNull Logger logger) {
        this.storage = storage;
        this.logger = logger;
    }

    public static void migrate(@NotNull StorageService storage) throws SQLException {
        storage.migrate("auction", List.of(
            new StorageService.Migration(1, (connection, stSvc) -> {
                String listingsTable = stSvc.table("auction_listings");
                String historyTable = stSvc.table("auction_history");
                String notificationsTable = stSvc.table("auction_notifications");
                boolean mysql = stSvc.dialect() == StorageService.Dialect.MYSQL;
                String idCol = mysql
                    ? "id BIGINT AUTO_INCREMENT PRIMARY KEY"
                    : "id INTEGER PRIMARY KEY AUTOINCREMENT";
                String blobType = mysql ? "MEDIUMBLOB NOT NULL" : "BLOB NOT NULL";

                try (Statement st = connection.createStatement()) {
                    String listingsIndex = mysql
                        ? ", KEY idx_ah_listings_seller (seller_uuid), KEY idx_ah_listings_expire (expire_at)"
                        : "";
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + listingsTable + " ("
                        + "id VARCHAR(36) NOT NULL PRIMARY KEY, "
                        + "seller_uuid VARCHAR(36) NOT NULL, "
                        + "seller_name VARCHAR(32) NOT NULL, "
                        + "item_bytes " + blobType + ", "
                        + "item_name VARCHAR(1024) NOT NULL, "
                        + "search_text TEXT NOT NULL, "
                        + "category VARCHAR(32) NOT NULL, "
                        + "amount INT NOT NULL, "
                        + "price DOUBLE NOT NULL, "
                        + "created_at BIGINT NOT NULL, "
                        + "expire_at BIGINT NOT NULL"
                        + listingsIndex + ")");

                    String historyIndex = mysql
                        ? ", KEY idx_ah_hist_seller (seller_uuid, sold_at), KEY idx_ah_hist_buyer (buyer_uuid, sold_at)"
                        : "";
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + historyTable + " ("
                        + idCol + ", "
                        + "seller_uuid VARCHAR(36) NOT NULL, "
                        + "seller_name VARCHAR(32) NOT NULL, "
                        + "buyer_uuid VARCHAR(36) NOT NULL, "
                        + "buyer_name VARCHAR(32) NOT NULL, "
                        + "item_bytes " + blobType + ", "
                        + "item_name VARCHAR(1024) NOT NULL, "
                        + "amount INT NOT NULL, "
                        + "price DOUBLE NOT NULL, "
                        + "sold_at BIGINT NOT NULL"
                        + historyIndex + ")");

                    String notifyIndex = mysql
                        ? ", KEY idx_ah_notify_seller (seller_uuid, id)"
                        : "";
                    st.executeUpdate("CREATE TABLE IF NOT EXISTS " + notificationsTable + " ("
                        + idCol + ", "
                        + "seller_uuid VARCHAR(36) NOT NULL, "
                        + "buyer_name VARCHAR(32) NOT NULL, "
                        + "item_label VARCHAR(1024) NOT NULL, "
                        + "price DOUBLE NOT NULL, "
                        + "sold_at BIGINT NOT NULL"
                        + notifyIndex + ")");

                    if (!mysql) {
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_ah_listings_seller")
                            + " ON " + listingsTable + " (seller_uuid)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_ah_listings_expire")
                            + " ON " + listingsTable + " (expire_at)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_ah_hist_seller")
                            + " ON " + historyTable + " (seller_uuid, sold_at)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_ah_hist_buyer")
                            + " ON " + historyTable + " (buyer_uuid, sold_at)");
                        st.executeUpdate("CREATE INDEX IF NOT EXISTS " + stSvc.table("idx_ah_notify_seller")
                            + " ON " + notificationsTable + " (seller_uuid, id)");
                    }
                }
            }),
            new StorageService.Migration(2, (connection, stSvc) -> {
                if (stSvc.dialect() != StorageService.Dialect.MYSQL) return;
                try (Statement st = connection.createStatement()) {
                    st.executeUpdate("ALTER TABLE " + stSvc.table("auction_listings")
                        + " MODIFY item_name TEXT NOT NULL, MODIFY search_text TEXT NOT NULL");
                    st.executeUpdate("ALTER TABLE " + stSvc.table("auction_history")
                        + " MODIFY item_name TEXT NOT NULL");
                    st.executeUpdate("ALTER TABLE " + stSvc.table("auction_notifications")
                        + " MODIFY item_label TEXT NOT NULL");
                }
            })
        ));
    }

    public void loadAllSync() {
        try {
            List<AuctionListing> loaded = this.storage.query(this::queryAllListings).join();
            synchronized (this.writeLock) {
                this.listingsById.clear();
                for (AuctionListing listing : loaded) {
                    this.listingsById.put(listing.id(), listing);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load auction listings from storage", e);
        }
    }

    public void clearCache() {
        synchronized (this.writeLock) {
            this.listingsById.clear();
        }
    }

    @NotNull
    public List<AuctionListing> allListings() {
        return List.copyOf(this.listingsById.values());
    }

    @Nullable
    public AuctionListing findById(@NotNull String id) {
        return this.listingsById.get(id);
    }

    public int countListingsBySeller(@NotNull UUID sellerId) {
        int count = 0;
        for (AuctionListing listing : this.listingsById.values()) {
            if (listing.sellerUuid().equals(sellerId)) {
                count++;
            }
        }
        return count;
    }

    @NotNull
    public List<AuctionListing> listingsBySeller(@NotNull UUID sellerId) {
        List<AuctionListing> out = new ArrayList<>();
        for (AuctionListing listing : this.listingsById.values()) {
            if (listing.sellerUuid().equals(sellerId)) {
                out.add(listing);
            }
        }
        out.sort(AuctionSort.NEWEST.comparator());
        return out;
    }

    public void addListing(@NotNull AuctionListing listing) {
        this.listingsById.put(listing.id(), listing);
        this.enqueueWrite(conn -> this.insertListingSql(conn, listing));
    }

    /**
     * Reverts a failed optimistic memory removal before persistence, or removes cleanly after reclaim.
     */
    @Nullable
    public AuctionListing removeFromMemory(@NotNull String id) {
        return this.listingsById.remove(id);
    }

    public void restoreInMemory(@NotNull AuctionListing listing) {
        this.listingsById.put(listing.id(), listing);
    }

    public void deleteListingSqlAsync(@NotNull String id) {
        this.enqueueWrite(conn -> {
            String sql = "DELETE FROM " + this.storage.table("auction_listings") + " WHERE id = ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, id);
                ps.executeUpdate();
            }
        });
    }

    /**
     * Persists a completed sale atomically in SQL: deletes listing, records history, and optionally
     * queues an offline sale notification when {@code offlineNotificationLabel != null}.
     */
    @NotNull
    public CompletableFuture<Void> completeSale(
        @NotNull AuctionListing listing,
        @NotNull UUID buyerUuid,
        @NotNull String buyerName,
        long soldAt,
        @Nullable String offlineNotificationLabel
    ) {
        this.listingsById.remove(listing.id());
        return this.enqueueWrite(conn -> {
            boolean previousAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                try (PreparedStatement del = conn.prepareStatement(
                    "DELETE FROM " + this.storage.table("auction_listings") + " WHERE id = ?")) {
                    del.setString(1, listing.id());
                    int deletedRows = del.executeUpdate();
                    if (deletedRows != 1) {
                        throw new SQLException("Expected to delete 1 auction listing (" + listing.id() + "), deleted " + deletedRows);
                    }
                }

                String histSql = "INSERT INTO " + this.storage.table("auction_history")
                    + " (seller_uuid, seller_name, buyer_uuid, buyer_name, item_bytes, item_name, amount, price, sold_at) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)";
                try (PreparedStatement hist = conn.prepareStatement(histSql)) {
                    hist.setString(1, listing.sellerUuid().toString());
                    hist.setString(2, listing.sellerName());
                    hist.setString(3, buyerUuid.toString());
                    hist.setString(4, buyerName);
                    hist.setBytes(5, listing.itemBytes());
                    hist.setString(6, listing.itemDisplayName());
                    hist.setInt(7, listing.amount());
                    hist.setDouble(8, listing.price());
                    hist.setLong(9, soldAt);
                    hist.executeUpdate();
                }

                if (offlineNotificationLabel != null) {
                    String notifySql = "INSERT INTO " + this.storage.table("auction_notifications")
                        + " (seller_uuid, buyer_name, item_label, price, sold_at) VALUES (?, ?, ?, ?, ?)";
                    try (PreparedStatement notify = conn.prepareStatement(notifySql)) {
                        notify.setString(1, listing.sellerUuid().toString());
                        notify.setString(2, buyerName);
                        notify.setString(3, offlineNotificationLabel);
                        notify.setDouble(4, listing.price());
                        notify.setLong(5, soldAt);
                        notify.executeUpdate();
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
                conn.setAutoCommit(previousAutoCommit);
            }
        });
    }

    @NotNull
    public CompletableFuture<AuctionHistorySummary> loadHistory(@NotNull UUID playerId) {
        return this.storage.query(conn -> {
            String sql = "SELECT id, seller_uuid, seller_name, buyer_uuid, buyer_name, item_bytes, item_name, amount, price, sold_at "
                + "FROM " + this.storage.table("auction_history")
                + " WHERE seller_uuid = ? OR buyer_uuid = ? ORDER BY sold_at DESC, id DESC";
            List<AuctionHistoryEntry> entries = new ArrayList<>();
            double totalSpent = 0D;
            double totalEarned = 0D;
            String uuidStr = playerId.toString();

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, uuidStr);
                ps.setString(2, uuidStr);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        UUID sellerUuid = UUID.fromString(rs.getString(2));
                        UUID buyerUuid = UUID.fromString(rs.getString(4));
                        double price = rs.getDouble(9);
                        AuctionHistoryEntry entry = new AuctionHistoryEntry(
                            rs.getLong(1),
                            sellerUuid,
                            rs.getString(3),
                            buyerUuid,
                            rs.getString(5),
                            rs.getBytes(6),
                            rs.getString(7),
                            rs.getInt(8),
                            price,
                            rs.getLong(10)
                        );
                        entries.add(entry);
                        if (buyerUuid.equals(playerId)) totalSpent += price;
                        if (sellerUuid.equals(playerId)) totalEarned += price;
                    }
                }
            }
            return new AuctionHistorySummary(entries, totalSpent, totalEarned);
        });
    }

    @NotNull
    public CompletableFuture<List<OfflineSaleNotification>> loadOfflineNotifications(@NotNull UUID sellerId) {
        return this.storage.query(conn -> {
            String sql = "SELECT id, seller_uuid, buyer_name, item_label, price, sold_at FROM "
                + this.storage.table("auction_notifications")
                + " WHERE seller_uuid = ? ORDER BY id ASC";
            List<OfflineSaleNotification> out = new ArrayList<>();
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, sellerId.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        out.add(new OfflineSaleNotification(
                            rs.getLong(1),
                            UUID.fromString(rs.getString(2)),
                            rs.getString(3),
                            rs.getString(4),
                            rs.getDouble(5),
                            rs.getLong(6)
                        ));
                    }
                }
            }
            return out;
        });
    }

    public void deleteNotificationsUpTo(@NotNull UUID sellerId, long maxId) {
        this.enqueueWrite(conn -> {
            String sql = "DELETE FROM " + this.storage.table("auction_notifications")
                + " WHERE seller_uuid = ? AND id <= ?";
            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setString(1, sellerId.toString());
                ps.setLong(2, maxId);
                ps.executeUpdate();
            }
        });
    }

    private List<AuctionListing> queryAllListings(@NotNull Connection conn) throws SQLException {
        String sql = "SELECT id, seller_uuid, seller_name, item_bytes, item_name, search_text, category, amount, price, created_at, expire_at "
            + "FROM " + this.storage.table("auction_listings");
        List<AuctionListing> out = new ArrayList<>();
        try (PreparedStatement ps = conn.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                out.add(new AuctionListing(
                    rs.getString(1),
                    UUID.fromString(rs.getString(2)),
                    rs.getString(3),
                    rs.getBytes(4),
                    rs.getString(5),
                    rs.getString(6),
                    rs.getString(7),
                    rs.getInt(8),
                    rs.getDouble(9),
                    rs.getLong(10),
                    rs.getLong(11)
                ));
            }
        }
        return out;
    }

    private void insertListingSql(@NotNull Connection conn, @NotNull AuctionListing listing) throws SQLException {
        String sql = "INSERT INTO " + this.storage.table("auction_listings")
            + " (id, seller_uuid, seller_name, item_bytes, item_name, search_text, category, amount, price, created_at, expire_at) "
            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, listing.id());
            ps.setString(2, listing.sellerUuid().toString());
            ps.setString(3, listing.sellerName());
            ps.setBytes(4, listing.itemBytes());
            ps.setString(5, listing.itemDisplayName());
            ps.setString(6, listing.searchText());
            ps.setString(7, listing.categoryId());
            ps.setInt(8, listing.amount());
            ps.setDouble(9, listing.price());
            ps.setLong(10, listing.createdAt());
            ps.setLong(11, listing.expireAt());
            ps.executeUpdate();
        }
    }

    public void flushSync(long timeoutSeconds) {
        CompletableFuture<Void> tail;
        synchronized (this.writeLock) {
            tail = this.writeChain;
        }
        try {
            tail.get(Math.max(1L, timeoutSeconds), java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            this.logger.log(Level.WARNING, "Timed out or failed flushing pending auction SQL writes", e);
        }
    }

    private CompletableFuture<Void> enqueueWrite(@NotNull StorageService.SqlConsumer<Connection> task) {
        synchronized (this.writeLock) {
            CompletableFuture<Void> next = this.writeChain
                .<Void>handle((ignored, err) -> null)
                .thenCompose(ignored -> this.storage.execute(task))
                .whenComplete((ignored, err) -> {
                    if (err != null) {
                        this.logger.log(Level.SEVERE, "Auction SQL write failed", err);
                    }
                });
            this.writeChain = next;
            return next;
        }
    }
}
