package sealmc.swe3tie.sealcore.core.storage;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;
import sealmc.swe3tie.sealcore.core.config.CoreSettings.StorageSettings;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.regex.Pattern;

/**
 * Shared SQL storage (SQLite or MySQL/MariaDB) for every module.
 * <p>
 * All queries run on a dedicated executor and return {@link CompletableFuture}s. Never block a
 * region/main thread on them; continue on the right scheduler instead. Modules version their
 * tables through {@link #migrate(String, List)}.
 */
public final class StorageService {

    private static final Pattern SAFE_PREFIX = Pattern.compile("^[A-Za-z0-9_]*$");
    private static final Pattern SAFE_DB_NAME = Pattern.compile("^[A-Za-z0-9_.-]+$");

    private final Plugin plugin;
    private volatile HikariDataSource dataSource;
    private volatile ExecutorService executor;
    private volatile Dialect dialect = Dialect.SQLITE;
    private volatile String tablePrefix = "sealcore_";

    public StorageService(@NotNull Plugin plugin) {
        this.plugin = plugin;
    }

    public void start(@NotNull StorageSettings settings) throws Exception {
        if (this.dataSource != null && this.dataSource.isRunning()) {
            throw new IllegalStateException("StorageService is already started");
        }
        String type = settings.type().trim().toLowerCase(java.util.Locale.ROOT);
        this.dialect = switch (type) {
            case "sqlite" -> Dialect.SQLITE;
            case "mysql", "mariadb" -> Dialect.MYSQL;
            default -> throw new IllegalArgumentException(
                "Unsupported storage.type '" + settings.type() + "' (expected sqlite, mysql, or mariadb)");
        };
        if (!SAFE_PREFIX.matcher(settings.tablePrefix()).matches()) {
            throw new IllegalArgumentException(
                "Invalid storage.table-prefix '" + settings.tablePrefix() + "' (allowed: A-Z, a-z, 0-9, _)");
        }
        this.tablePrefix = settings.tablePrefix();

        long connTimeoutMs = Math.max(250L, settings.connectionTimeoutMs());
        long maxLifetimeMs = settings.maxLifetimeMs() == 0L ? 0L : Math.max(30_000L, settings.maxLifetimeMs());

        HikariConfig config = new HikariConfig();
        config.setPoolName("SealCore-" + this.dialect.name());
        config.setConnectionTimeout(connTimeoutMs);
        config.setMaxLifetime(maxLifetimeMs);

        int threads;
        if (this.dialect == Dialect.SQLITE) {
            Path dataDir = this.plugin.getDataFolder().toPath().resolve("data").toAbsolutePath().normalize();
            Path dbFile = dataDir.resolve(settings.file()).toAbsolutePath().normalize();
            if (!dbFile.startsWith(dataDir) || dbFile.equals(dataDir)) {
                throw new IllegalArgumentException("storage.file escapes plugin data directory: " + settings.file());
            }
            Files.createDirectories(dbFile.getParent());
            config.setDriverClassName("org.sqlite.JDBC");
            config.setJdbcUrl("jdbc:sqlite:" + dbFile);
            // SQLite allows a single writer; one connection avoids SQLITE_BUSY entirely.
            config.setMaximumPoolSize(1);
            config.addDataSourceProperty("journal_mode", "WAL");
            config.addDataSourceProperty("synchronous", "NORMAL");
            config.addDataSourceProperty("foreign_keys", "true");
            config.addDataSourceProperty("busy_timeout", "5000");
            threads = 1;
        } else {
            if (settings.port() < 1 || settings.port() > 65535) {
                throw new IllegalArgumentException("Invalid storage.port: " + settings.port());
            }
            if (settings.host().isBlank() || settings.host().contains("/") || settings.host().contains("?")) {
                throw new IllegalArgumentException("Invalid storage.host: " + settings.host());
            }
            if (!SAFE_DB_NAME.matcher(settings.database()).matches()) {
                throw new IllegalArgumentException("Invalid storage.database: " + settings.database());
            }
            config.setDriverClassName("com.mysql.cj.jdbc.Driver");
            String sslParams = "useSSL=" + settings.useSsl()
                + (settings.useSsl() ? "" : "&allowPublicKeyRetrieval=true");
            config.setJdbcUrl("jdbc:mysql://" + settings.host() + ":" + settings.port() + "/" + settings.database()
                + "?" + sslParams + "&characterEncoding=utf8&useUnicode=true&serverTimezone=UTC");
            config.setUsername(settings.username());
            config.setPassword(settings.password());
            config.setMaximumPoolSize(settings.maximumPoolSize());
            config.setMinimumIdle(Math.min(settings.minimumIdle(), settings.maximumPoolSize()));
            config.addDataSourceProperty("cachePrepStmts", "true");
            config.addDataSourceProperty("prepStmtCacheSize", "250");
            config.addDataSourceProperty("prepStmtCacheSqlLimit", "2048");
            config.addDataSourceProperty("useServerPrepStmts", "true");
            config.addDataSourceProperty("rewriteBatchedStatements", "true");
            threads = settings.maximumPoolSize();
        }

        this.dataSource = new HikariDataSource(config);
        this.executor = Executors.newFixedThreadPool(threads, namedFactory());

        try (Connection connection = this.dataSource.getConnection(); Statement st = connection.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS " + this.table("schema")
                + " (owner VARCHAR(64) NOT NULL PRIMARY KEY, version INT NOT NULL)");
        }
    }

    public void close() {
        if (this.executor != null) {
            this.executor.shutdown();
            try {
                if (!this.executor.awaitTermination(10, TimeUnit.SECONDS)) {
                    this.plugin.getLogger().warning("Storage tasks did not finish within 10s; forcing shutdown.");
                    this.executor.shutdownNow();
                }
            } catch (InterruptedException e) {
                this.executor.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }
        if (this.dataSource != null) this.dataSource.close();
    }

    public boolean isRunning() {
        return this.dataSource != null && this.dataSource.isRunning();
    }

    @NotNull
    public Dialect dialect() {
        return this.dialect;
    }

    /** Prefixed table name, e.g. {@code table("homes")} → {@code sealcore_homes}. */
    @NotNull
    public String table(@NotNull String name) {
        return this.tablePrefix + name;
    }

    /** Runs a query on the storage executor. */
    @NotNull
    public <T> CompletableFuture<T> query(@NotNull SqlFunction<Connection, T> work) {
        ExecutorService exec = this.executor;
        HikariDataSource ds = this.dataSource;
        if (exec == null || ds == null || exec.isShutdown() || !ds.isRunning()) {
            return CompletableFuture.failedFuture(new IllegalStateException("StorageService is not running"));
        }
        return CompletableFuture.supplyAsync(() -> {
            try (Connection connection = ds.getConnection()) {
                return work.apply(connection);
            } catch (SQLException e) {
                throw new CompletionException(e);
            }
        }, exec);
    }

    /** Runs an update on the storage executor. */
    @NotNull
    public CompletableFuture<Void> execute(@NotNull SqlConsumer<Connection> work) {
        return this.query(connection -> {
            work.accept(connection);
            return null;
        });
    }

    /**
     * Applies pending schema migrations for {@code owner} (usually a module id), in a transaction
     * per step. Blocks the calling thread: call from module enable, never from a gameplay handler.
     */
    public void migrate(@NotNull String owner, @NotNull List<Migration> migrations) throws SQLException {
        Set<Integer> seen = new HashSet<>();
        for (Migration m : migrations) {
            if (m.version() <= 0 || !seen.add(m.version())) {
                throw new IllegalArgumentException("Invalid or duplicate migration version " + m.version() + " for " + owner);
            }
        }
        try (Connection connection = this.dataSource.getConnection()) {
            int current = 0;
            try (PreparedStatement ps = connection.prepareStatement("SELECT version FROM " + this.table("schema") + " WHERE owner = ?")) {
                ps.setString(1, owner);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) current = rs.getInt(1);
                }
            }

            List<Migration> pending = migrations.stream()
                .sorted((a, b) -> Integer.compare(a.version(), b.version()))
                .toList();

            for (Migration migration : pending) {
                if (migration.version() <= current) continue;
                boolean auto = connection.getAutoCommit();
                connection.setAutoCommit(false);
                Throwable failure = null;
                try {
                    migration.apply(connection, this);
                    try (PreparedStatement ps = connection.prepareStatement(this.dialect.upsertSchema(this.table("schema")))) {
                        ps.setString(1, owner);
                        ps.setInt(2, migration.version());
                        ps.executeUpdate();
                    }
                    connection.commit();
                    current = migration.version();
                    this.plugin.getLogger().info("Applied " + owner + " schema v" + current);
                } catch (Throwable e) {
                    failure = e;
                    try {
                        connection.rollback();
                    } catch (SQLException suppressed) {
                        e.addSuppressed(suppressed);
                    }
                    throw e;
                } finally {
                    try {
                        connection.setAutoCommit(auto);
                    } catch (SQLException suppressed) {
                        if (failure != null) {
                            failure.addSuppressed(suppressed);
                        } else {
                            throw suppressed;
                        }
                    }
                }
            }
        }
    }

    private ThreadFactory namedFactory() {
        AtomicInteger counter = new AtomicInteger();
        return runnable -> {
            Thread thread = new Thread(runnable, "SealCore-Storage-" + counter.incrementAndGet());
            thread.setDaemon(true);
            thread.setUncaughtExceptionHandler((t, e) -> this.plugin.getLogger().log(Level.SEVERE, "Storage thread error", e));
            return thread;
        };
    }

    /** One schema step. Versions start at 1 and must be unique per owner. */
    public record Migration(int version, @NotNull SqlStep step) {
        void apply(Connection connection, StorageService storage) throws SQLException {
            this.step.apply(connection, storage);
        }
    }

    @FunctionalInterface
    public interface SqlStep {
        void apply(@NotNull Connection connection, @NotNull StorageService storage) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlFunction<I, O> {
        O apply(@NotNull I input) throws SQLException;
    }

    @FunctionalInterface
    public interface SqlConsumer<I> {
        void accept(@NotNull I input) throws SQLException;
    }

    public enum Dialect {
        SQLITE {
            @Override
            String upsertSchema(String table) {
                return "INSERT INTO " + table + " (owner, version) VALUES (?, ?) ON CONFLICT(owner) DO UPDATE SET version = excluded.version";
            }
        },
        MYSQL {
            @Override
            String upsertSchema(String table) {
                return "INSERT INTO " + table + " (owner, version) VALUES (?, ?) ON DUPLICATE KEY UPDATE version = VALUES(version)";
            }
        };

        abstract String upsertSchema(String table);
    }
}
