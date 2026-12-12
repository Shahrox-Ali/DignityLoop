package com.example.myapplication.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.net.ConnectivityManager;
import android.net.NetworkCapabilities;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;

import com.example.myapplication.BuildConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Mirrors the local SQLite database to TiDB Cloud over JDBC.
 *
 * SQLite stays the app's working database (fast, works offline). After changes, the whole
 * dataset is copied to TiDB in one transaction on a background thread, so the cloud copy
 * always matches the device. Photos stay on the phone; only their file paths are uploaded.
 *
 * DEMO ONLY: the TiDB credentials are compiled into the APK and can be extracted from it.
 */
public final class CloudSync {

    private static final String TAG = "CloudSync";
    private static final String PREFS = "cloud_sync";
    private static final long DEBOUNCE_MS = 1500;

    /** Child tables first so deletes are clean; inserts run in reverse. */
    private static final String[] TABLES_DELETE_ORDER = {
            DatabaseHelper.T_REPORTS, DatabaseHelper.T_NOTIFICATIONS, DatabaseHelper.T_REQUESTS,
            DatabaseHelper.T_DONATIONS, DatabaseHelper.T_USERS
    };

    private static final String[] CLOUD_SCHEMA = {
            "CREATE TABLE IF NOT EXISTS users ("
                    + "id BIGINT PRIMARY KEY, name VARCHAR(100) NOT NULL, email VARCHAR(255) NOT NULL UNIQUE, "
                    + "phone VARCHAR(32), city VARCHAR(100), password_hash CHAR(64) NOT NULL, salt CHAR(32) NOT NULL, "
                    + "role VARCHAR(16) NOT NULL, is_active TINYINT NOT NULL DEFAULT 1, created_at BIGINT NOT NULL)",
            "CREATE TABLE IF NOT EXISTS donations ("
                    + "id BIGINT PRIMARY KEY, donor_id BIGINT NOT NULL, title VARCHAR(120) NOT NULL, "
                    + "category VARCHAR(40) NOT NULL, description TEXT, quantity INT NOT NULL, "
                    + "available_quantity INT NOT NULL, item_condition VARCHAR(20) NOT NULL, image_path TEXT, "
                    + "location VARCHAR(120), status VARCHAR(16) NOT NULL, report_count INT NOT NULL DEFAULT 0, "
                    + "created_at BIGINT NOT NULL, updated_at BIGINT NOT NULL, KEY idx_donor (donor_id))",
            "CREATE TABLE IF NOT EXISTS requests ("
                    + "id BIGINT PRIMARY KEY, donation_id BIGINT NOT NULL, receiver_id BIGINT NOT NULL, "
                    + "donor_id BIGINT NOT NULL, quantity INT NOT NULL, message TEXT, status VARCHAR(16) NOT NULL, "
                    + "created_at BIGINT NOT NULL, updated_at BIGINT NOT NULL, "
                    + "KEY idx_receiver (receiver_id), KEY idx_req_donor (donor_id))",
            "CREATE TABLE IF NOT EXISTS notifications ("
                    + "id BIGINT PRIMARY KEY, user_id BIGINT NOT NULL, title VARCHAR(120) NOT NULL, "
                    + "message TEXT NOT NULL, is_read TINYINT NOT NULL DEFAULT 0, created_at BIGINT NOT NULL, "
                    + "KEY idx_user (user_id))",
            "CREATE TABLE IF NOT EXISTS reports ("
                    + "donation_id BIGINT NOT NULL, user_id BIGINT NOT NULL, reason TEXT, created_at BIGINT NOT NULL, "
                    + "PRIMARY KEY (donation_id, user_id))"
    };

    public interface Listener {
        void onSyncFinished(boolean success, @Nullable String error);
    }

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static Runnable pending;
    /** SQLite total_changes() at the last successful sync; -1 forces the first sync. */
    private static long syncedChanges = -1;

    private CloudSync() {}

    public static boolean isConfigured() {
        return !BuildConfig.TIDB_HOST.isEmpty() && !BuildConfig.TIDB_USER.isEmpty();
    }

    /** Schedules a sync shortly (repeated calls are merged). Skips when nothing changed. */
    public static void requestSync(Context context) {
        if (!isConfigured()) return;
        Context app = context.getApplicationContext();
        if (pending != null) MAIN.removeCallbacks(pending);
        pending = () -> EXECUTOR.execute(() -> syncBlocking(app, false));
        MAIN.postDelayed(pending, DEBOUNCE_MS);
    }

    /** Syncs now, even if nothing changed, and reports the result on the main thread. */
    public static void syncNow(Context context, @Nullable Listener listener) {
        Context app = context.getApplicationContext();
        EXECUTOR.execute(() -> {
            String error = isConfigured() ? syncBlocking(app, true) : "TiDB is not configured";
            if (listener != null) MAIN.post(() -> listener.onSyncFinished(error == null, error));
        });
    }

    public static long lastSyncTime(Context context) {
        return prefs(context).getLong("last_sync", 0);
    }

    @Nullable
    public static String lastError(Context context) {
        return prefs(context).getString("last_error", null);
    }

    /** @return null on success, or the error message. Runs on the background executor. */
    @Nullable
    private static String syncBlocking(Context context, boolean force) {
        SQLiteDatabase local = DatabaseHelper.getInstance(context).getWritableDatabase();
        long changes = totalChanges(local);
        if (!force && changes == syncedChanges) return null;
        if (!isOnline(context)) return record(context, "No internet connection");

        try {
            Class.forName("com.mysql.jdbc.Driver");
        } catch (ClassNotFoundException e) {
            return record(context, "MySQL driver missing");
        }

        try (Connection conn = DriverManager.getConnection(jdbcUrl(),
                BuildConfig.TIDB_USER, BuildConfig.TIDB_PASSWORD)) {
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE DATABASE IF NOT EXISTS `" + BuildConfig.TIDB_DATABASE + "`");
                // setCatalog() doesn't switch databases on TiDB with this driver; USE does.
                st.execute("USE `" + BuildConfig.TIDB_DATABASE + "`");
                for (String ddl : CLOUD_SCHEMA) st.execute(ddl);
            }

            conn.setAutoCommit(false);
            try {
                try (Statement st = conn.createStatement()) {
                    for (String t : TABLES_DELETE_ORDER) st.executeUpdate("DELETE FROM " + t);
                }
                for (int i = TABLES_DELETE_ORDER.length - 1; i >= 0; i--) {
                    copyTable(local, conn, TABLES_DELETE_ORDER[i]);
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
            syncedChanges = changes;
            prefs(context).edit()
                    .putLong("last_sync", System.currentTimeMillis())
                    .remove("last_error")
                    .apply();
            Log.i(TAG, "Synced to TiDB");
            return null;
        } catch (SQLException e) {
            Log.w(TAG, "TiDB sync failed", e);
            return record(context, e.getMessage() != null ? e.getMessage() : e.toString());
        }
    }

    /** Copies every row of a local table into the same-named cloud table. */
    private static void copyTable(SQLiteDatabase local, Connection conn, String table)
            throws SQLException {
        try (Cursor c = local.rawQuery("SELECT * FROM " + table, null)) {
            if (!c.moveToFirst()) return;
            String[] cols = c.getColumnNames();
            StringBuilder sql = new StringBuilder("INSERT INTO ").append(table).append(" (");
            StringBuilder marks = new StringBuilder();
            for (int i = 0; i < cols.length; i++) {
                if (i > 0) {
                    sql.append(", ");
                    marks.append(", ");
                }
                sql.append('`').append(cols[i]).append('`');
                marks.append('?');
            }
            sql.append(") VALUES (").append(marks).append(')');
            try (PreparedStatement ps = conn.prepareStatement(sql.toString())) {
                do {
                    for (int i = 0; i < cols.length; i++) {
                        switch (c.getType(i)) {
                            case Cursor.FIELD_TYPE_NULL: ps.setObject(i + 1, null); break;
                            case Cursor.FIELD_TYPE_INTEGER: ps.setLong(i + 1, c.getLong(i)); break;
                            case Cursor.FIELD_TYPE_FLOAT: ps.setDouble(i + 1, c.getDouble(i)); break;
                            default: ps.setString(i + 1, c.getString(i));
                        }
                    }
                    ps.addBatch();
                } while (c.moveToNext());
                ps.executeBatch();
            }
        }
    }

    private static String jdbcUrl() {
        // TiDB Cloud requires TLS; the server certificate is checked against the phone's CAs.
        return "jdbc:mysql://" + BuildConfig.TIDB_HOST + ":" + BuildConfig.TIDB_PORT + "/"
                + "?useSSL=true&requireSSL=true&verifyServerCertificate=true"
                + "&enabledTLSProtocols=TLSv1.2"
                + "&useUnicode=true&characterEncoding=UTF-8"
                + "&rewriteBatchedStatements=true"
                + "&connectTimeout=15000&socketTimeout=30000";
    }

    private static long totalChanges(SQLiteDatabase db) {
        try (Cursor c = db.rawQuery("SELECT total_changes()", null)) {
            return c.moveToFirst() ? c.getLong(0) : -1;
        }
    }

    private static boolean isOnline(Context context) {
        ConnectivityManager cm = context.getSystemService(ConnectivityManager.class);
        if (cm == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private static String record(Context context, String error) {
        prefs(context).edit().putString("last_error", error).apply();
        return error;
    }

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }
}
