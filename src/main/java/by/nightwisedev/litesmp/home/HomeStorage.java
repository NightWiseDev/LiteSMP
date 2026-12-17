package by.nightwisedev.litesmp.home;

import java.io.File;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Database access for homes (SQLite or MySQL).
 * <p>
 * All queries run on one dedicated background thread, so the main server thread never waits for
 * the database (except once at startup, when everything is loaded) and writes keep their order.
 * The JDBC drivers for both databases ship with Paper, so no extra libraries are needed.
 */
public final class HomeStorage {

    private enum Dialect {
        SQLITE("org.sqlite.JDBC",
                "INSERT INTO litesmp_homes (owner, name, world, x, y, z, yaw, pitch) VALUES (?,?,?,?,?,?,?,?) "
                        + "ON CONFLICT(owner, name) DO UPDATE SET world=excluded.world, x=excluded.x, y=excluded.y, "
                        + "z=excluded.z, yaw=excluded.yaw, pitch=excluded.pitch"),
        MYSQL("com.mysql.cj.jdbc.Driver",
                "INSERT INTO litesmp_homes (owner, name, world, x, y, z, yaw, pitch) VALUES (?,?,?,?,?,?,?,?) "
                        + "ON DUPLICATE KEY UPDATE world=VALUES(world), x=VALUES(x), y=VALUES(y), "
                        + "z=VALUES(z), yaw=VALUES(yaw), pitch=VALUES(pitch)");

        final String driverClass;
        final String upsertSql;

        Dialect(String driverClass, String upsertSql) {
            this.driverClass = driverClass;
            this.upsertSql = upsertSql;
        }
    }

    private static final String CREATE_TABLE =
            "CREATE TABLE IF NOT EXISTS litesmp_homes ("
                    + "owner VARCHAR(36) NOT NULL, name VARCHAR(16) NOT NULL, world VARCHAR(64) NOT NULL, "
                    + "x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL, "
                    + "yaw FLOAT NOT NULL, pitch FLOAT NOT NULL, PRIMARY KEY (owner, name))";

    private final Dialect dialect;
    private final String url;
    private final String user;
    private final String password;
    private final Logger logger;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "LiteSMP-Storage");
        thread.setDaemon(true);
        return thread;
    });

    private Connection connection; // only touched from the storage thread

    private HomeStorage(Dialect dialect, String url, String user, String password, Logger logger) {
        this.dialect = dialect;
        this.url = url;
        this.user = user;
        this.password = password;
        this.logger = logger;
    }

    public static HomeStorage sqlite(File file, Logger logger) {
        return new HomeStorage(Dialect.SQLITE, "jdbc:sqlite:" + file.getAbsolutePath(), null, null, logger);
    }

    public static HomeStorage mysql(String host, int port, String database, String user, String password,
                                    boolean ssl, Logger logger) {
        String url = "jdbc:mysql://" + host + ":" + port + "/" + database
                + "?useSSL=" + ssl + "&allowPublicKeyRetrieval=true&characterEncoding=utf8&serverTimezone=UTC";
        return new HomeStorage(Dialect.MYSQL, url, user, password, logger);
    }

    /** True for MySQL: several servers may share the data, so a player's homes are re-read on join. */
    public boolean isShared() {
        return dialect == Dialect.MYSQL;
    }

    public String typeName() {
        return dialect.name().toLowerCase();
    }

    /** Connects and creates the table. Blocks until done; throws if the database cannot be used. */
    public void init() throws SQLException {
        await(() -> {
            try {
                Class.forName(dialect.driverClass);
            } catch (ClassNotFoundException e) {
                throw new SQLException("JDBC driver " + dialect.driverClass + " is not available on this server", e);
            }
            try (Statement statement = connection().createStatement()) {
                statement.execute(CREATE_TABLE);
            }
            return null;
        });
    }

    /** Reads every home. Used once at startup. */
    public Map<UUID, Map<String, Home>> loadAll() throws SQLException {
        return await(() -> {
            Map<UUID, Map<String, Home>> result = new HashMap<>();
            try (Statement statement = connection().createStatement();
                 ResultSet rows = statement.executeQuery("SELECT owner, name, world, x, y, z, yaw, pitch FROM litesmp_homes")) {
                while (rows.next()) {
                    readRow(rows, result);
                }
            }
            return result;
        });
    }

    /** Reads the homes of one player in the background. */
    public CompletableFuture<Map<String, Home>> loadPlayer(UUID owner) {
        CompletableFuture<Map<String, Home>> future = new CompletableFuture<>();
        executor.execute(() -> {
            try (PreparedStatement statement = connection().prepareStatement(
                    "SELECT owner, name, world, x, y, z, yaw, pitch FROM litesmp_homes WHERE owner = ?")) {
                statement.setString(1, owner.toString());
                Map<UUID, Map<String, Home>> result = new HashMap<>();
                try (ResultSet rows = statement.executeQuery()) {
                    while (rows.next()) {
                        readRow(rows, result);
                    }
                }
                future.complete(result.getOrDefault(owner, new TreeMap<>()));
            } catch (SQLException e) {
                future.completeExceptionally(e);
            }
        });
        return future;
    }

    public void save(UUID owner, String name, Home home) {
        executor.execute(() -> {
            try (PreparedStatement statement = connection().prepareStatement(dialect.upsertSql)) {
                statement.setString(1, owner.toString());
                statement.setString(2, name);
                statement.setString(3, home.world());
                statement.setDouble(4, home.x());
                statement.setDouble(5, home.y());
                statement.setDouble(6, home.z());
                statement.setFloat(7, home.yaw());
                statement.setFloat(8, home.pitch());
                statement.executeUpdate();
            } catch (SQLException e) {
                logger.severe("Could not save home '" + name + "': " + e.getMessage());
            }
        });
    }

    public void delete(UUID owner, String name) {
        executor.execute(() -> {
            try (PreparedStatement statement = connection().prepareStatement(
                    "DELETE FROM litesmp_homes WHERE owner = ? AND name = ?")) {
                statement.setString(1, owner.toString());
                statement.setString(2, name);
                statement.executeUpdate();
            } catch (SQLException e) {
                logger.severe("Could not delete home '" + name + "': " + e.getMessage());
            }
        });
    }

    /** Waits (up to 10 s) for queued writes to finish, then closes the connection. */
    public void close() {
        executor.execute(() -> {
            try {
                if (connection != null) {
                    connection.close();
                }
            } catch (SQLException ignored) {
                // closing on shutdown, nothing useful to do
            }
        });
        executor.shutdown();
        try {
            if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
                logger.warning("Storage did not finish writing in time.");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ---- internals (storage thread only) ----

    private Connection connection() throws SQLException {
        if (connection == null || connection.isClosed() || !connection.isValid(2)) {
            connection = user == null ? DriverManager.getConnection(url) : DriverManager.getConnection(url, user, password);
        }
        return connection;
    }

    private static void readRow(ResultSet rows, Map<UUID, Map<String, Home>> into) throws SQLException {
        UUID owner;
        try {
            owner = UUID.fromString(rows.getString("owner"));
        } catch (IllegalArgumentException e) {
            return;
        }
        into.computeIfAbsent(owner, key -> new TreeMap<>()).put(rows.getString("name"),
                new Home(rows.getString("world"), rows.getDouble("x"), rows.getDouble("y"), rows.getDouble("z"),
                        rows.getFloat("yaw"), rows.getFloat("pitch")));
    }

    private <T> T await(Callable<T> task) throws SQLException {
        try {
            return executor.submit(task).get();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new SQLException("Interrupted while waiting for the database", e);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof SQLException sql) {
                throw sql;
            }
            throw new SQLException(e.getCause());
        }
    }
}
