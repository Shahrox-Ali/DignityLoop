package com.example.myapplication.data;

import android.util.Log;

import com.example.myapplication.BuildConfig;
import com.example.myapplication.model.User;
import com.example.myapplication.util.PasswordUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * Online database: every read and write goes to TiDB Cloud over JDBC (MySQL protocol, TLS).
 *
 * Keeps a small pool of open connections because opening a TLS connection takes a
 * second or more. Never call from the main thread; use {@link com.example.myapplication.util.Async}.
 *
 * DEMO SETUP: the database credentials are compiled into the APK.
 */
public final class Db {

    private static final String TAG = "Db";
    private static final int POOL_SIZE = 3;

    public static final String DEFAULT_ADMIN_EMAIL = "admin@dignityloop.com";
    public static final String DEFAULT_ADMIN_PASSWORD = "Admin@123";

    /** Schema in MySQL/TiDB syntax. Created on first use if missing. */
    static final String[] SCHEMA = {
            "CREATE TABLE IF NOT EXISTS users ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, name VARCHAR(100) NOT NULL, "
                    + "email VARCHAR(255) NOT NULL UNIQUE, phone VARCHAR(32), city VARCHAR(100), "
                    + "password_hash CHAR(64) NOT NULL, salt CHAR(32) NOT NULL, role VARCHAR(16) NOT NULL, "
                    + "is_active TINYINT NOT NULL DEFAULT 1, created_at BIGINT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS donations ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, donor_id BIGINT NOT NULL, "
                    + "title VARCHAR(120) NOT NULL, category VARCHAR(40) NOT NULL, description TEXT, "
                    + "quantity INT NOT NULL, available_quantity INT NOT NULL, "
                    + "item_condition VARCHAR(20) NOT NULL, has_image TINYINT NOT NULL DEFAULT 0, "
                    + "location VARCHAR(120), status VARCHAR(16) NOT NULL, "
                    + "report_count INT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL, "
                    + "updated_at BIGINT NOT NULL, KEY idx_donor (donor_id), KEY idx_status (status))",
            "CREATE TABLE IF NOT EXISTS donation_images ("
                    + "donation_id BIGINT PRIMARY KEY, thumb MEDIUMBLOB, full_image MEDIUMBLOB, "
                    + "updated_at BIGINT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS requests ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, donation_id BIGINT NOT NULL, "
                    + "receiver_id BIGINT NOT NULL, donor_id BIGINT NOT NULL, quantity INT NOT NULL, "
                    + "message TEXT, status VARCHAR(16) NOT NULL, created_at BIGINT NOT NULL, "
                    + "updated_at BIGINT NOT NULL, KEY idx_receiver (receiver_id), "
                    + "KEY idx_req_donor (donor_id), KEY idx_req_donation (donation_id))",
            "CREATE TABLE IF NOT EXISTS notifications ("
                    + "id BIGINT AUTO_INCREMENT PRIMARY KEY, user_id BIGINT NOT NULL, "
                    + "title VARCHAR(120) NOT NULL, message TEXT NOT NULL, "
                    + "is_read TINYINT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL, "
                    + "KEY idx_user (user_id))",
            "CREATE TABLE IF NOT EXISTS reports ("
                    + "donation_id BIGINT NOT NULL, user_id BIGINT NOT NULL, reason TEXT, "
                    + "created_at BIGINT NOT NULL, PRIMARY KEY (donation_id, user_id))"
    };

    /** A unit of database work. */
    public interface Work<T> {
        T run(Connection c) throws SQLException;
    }

    private static final BlockingQueue<Connection> POOL = new ArrayBlockingQueue<>(POOL_SIZE);
    private static volatile boolean schemaReady;

    private Db() {}

    /** Runs work on a pooled connection (auto-commit). Retries once if the connection dropped. */
    public static <T> T query(Work<T> work) throws SQLException {
        for (int attempt = 0; ; attempt++) {
            Connection c = borrow();
            boolean broken = false;
            try {
                return work.run(c);
            } catch (SQLException e) {
                broken = isConnectionError(e);
                if (broken && attempt == 0) continue;
                throw e;
            } finally {
                release(c, broken);
            }
        }
    }

    /** Runs work in a single transaction; rolls back on any error. */
    public static <T> T tx(Work<T> work) throws SQLException {
        Connection c = borrow();
        boolean broken = false;
        try {
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (SQLException | RuntimeException e) {
                try {
                    c.rollback();
                } catch (SQLException ignored) {
                    broken = true;
                }
                throw e;
            } finally {
                try {
                    c.setAutoCommit(true);
                } catch (SQLException e) {
                    broken = true;
                }
            }
        } catch (SQLException e) {
            broken = broken || isConnectionError(e);
            throw e;
        } finally {
            release(c, broken);
        }
    }

    // ---- helpers used by the DAOs ----

    public static long insert(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, args);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : -1;
            }
        }
    }

    public static int update(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            return ps.executeUpdate();
        }
    }

    public static long count(Connection c, String sql, Object... args) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, args);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0;
            }
        }
    }

    public static void bind(PreparedStatement ps, Object... args) throws SQLException {
        for (int i = 0; i < args.length; i++) ps.setObject(i + 1, args[i]);
    }

    // ---- pool ----

    private static Connection borrow() throws SQLException {
        Connection c = POOL.poll();
        if (c != null) {
            try {
                if (c.isValid(3)) return c;
            } catch (SQLException ignored) {
                // fall through and reconnect
            }
            closeQuietly(c);
        }
        return open();
    }

    private static void release(Connection c, boolean broken) {
        if (broken || !POOL.offer(c)) closeQuietly(c);
    }

    private static Connection open() throws SQLException {
        if (BuildConfig.TIDB_HOST.isEmpty()) {
            throw new SQLException("Online database is not configured (tidb.properties missing)");
        }
        try {
            Class.forName("com.mysql.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            throw new SQLException("MySQL driver missing", e);
        }
        String url = "jdbc:mysql://" + BuildConfig.TIDB_HOST + ":" + BuildConfig.TIDB_PORT + "/"
                + BuildConfig.TIDB_DATABASE
                + "?useSSL=true&requireSSL=true&verifyServerCertificate=true"
                + "&enabledTLSProtocols=TLSv1.2"
                + "&useUnicode=true&characterEncoding=UTF-8"
                + "&connectTimeout=15000&socketTimeout=30000&tcpKeepAlive=true";
        Connection c;
        try {
            c = DriverManager.getConnection(url, BuildConfig.TIDB_USER, BuildConfig.TIDB_PASSWORD);
        } catch (SQLException e) {
            if (e.getMessage() != null && e.getMessage().contains("Unknown database")) {
                c = createDatabaseAndConnect(url);
            } else {
                throw e;
            }
        }
        ensureSchema(c);
        return c;
    }

    private static Connection createDatabaseAndConnect(String url) throws SQLException {
        String base = url.replace("/" + BuildConfig.TIDB_DATABASE + "?", "/?");
        try (Connection c = DriverManager.getConnection(base, BuildConfig.TIDB_USER, BuildConfig.TIDB_PASSWORD);
             Statement st = c.createStatement()) {
            st.execute("CREATE DATABASE IF NOT EXISTS `" + BuildConfig.TIDB_DATABASE + "`");
        }
        return DriverManager.getConnection(url, BuildConfig.TIDB_USER, BuildConfig.TIDB_PASSWORD);
    }

    private static synchronized void ensureSchema(Connection c) throws SQLException {
        if (schemaReady) return;
        try (Statement st = c.createStatement()) {
            for (String ddl : SCHEMA) st.execute(ddl);
        }
        if (count(c, "SELECT COUNT(*) FROM users WHERE role = ?", User.ROLE_ADMIN) == 0) {
            String salt = PasswordUtils.generateSalt();
            insert(c, "INSERT INTO users (name, email, phone, city, password_hash, salt, role, is_active, created_at) "
                            + "VALUES (?, ?, '', '', ?, ?, ?, 1, ?)",
                    "DignityLoop Admin", DEFAULT_ADMIN_EMAIL,
                    PasswordUtils.hash(DEFAULT_ADMIN_PASSWORD, salt), salt, User.ROLE_ADMIN,
                    System.currentTimeMillis());
        }
        schemaReady = true;
        Log.i(TAG, "Schema ready");
    }

    private static boolean isConnectionError(SQLException e) {
        String state = e.getSQLState();
        return (state != null && state.startsWith("08"))
                || e.getClass().getName().contains("CommunicationsException");
    }

    private static void closeQuietly(Connection c) {
        try {
            c.close();
        } catch (SQLException ignored) {
            // nothing to do
        }
    }

    /** Turns a database error into a short message for the user. */
    public static String friendlyError(Throwable t) {
        if (t instanceof SQLException) {
            SQLException e = (SQLException) t;
            if (isConnectionError(e) || e.getCause() instanceof java.io.IOException) {
                return "Can't reach the server. Check your internet connection and try again.";
            }
        }
        String m = t.getMessage();
        return m != null && !m.isEmpty() ? m : "Something went wrong. Please try again.";
    }
}
