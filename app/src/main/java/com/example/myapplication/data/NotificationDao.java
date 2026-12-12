package com.example.myapplication.data;

import com.example.myapplication.model.AppNotification;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** In-app notifications stored online, so users see them on any device. */
public class NotificationDao {

    /** Insert inside an existing connection/transaction. */
    static void insert(Connection c, long userId, String title, String message) throws SQLException {
        Db.update(c, "INSERT INTO notifications (user_id, title, message, is_read, created_at) "
                + "VALUES (?, ?, ?, 0, ?)", userId, title, message, System.currentTimeMillis());
    }

    public List<AppNotification> getForUser(long userId) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM notifications WHERE user_id = ? "
                    + "ORDER BY created_at DESC, id DESC LIMIT 200")) {
                ps.setLong(1, userId);
                List<AppNotification> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        AppNotification n = new AppNotification();
                        n.id = rs.getLong("id");
                        n.userId = rs.getLong("user_id");
                        n.title = rs.getString("title");
                        n.message = rs.getString("message");
                        n.read = rs.getInt("is_read") == 1;
                        n.createdAt = rs.getLong("created_at");
                        list.add(n);
                    }
                }
                return list;
            }
        });
    }

    public int unreadCount(long userId) throws SQLException {
        return Db.query(c -> (int) Db.count(c,
                "SELECT COUNT(*) FROM notifications WHERE user_id = ? AND is_read = 0", userId));
    }

    public void markAllRead(long userId) throws SQLException {
        Db.query(c -> Db.update(c, "UPDATE notifications SET is_read = 1 WHERE user_id = ? AND is_read = 0", userId));
    }

    public void clearAll(long userId) throws SQLException {
        Db.query(c -> Db.update(c, "DELETE FROM notifications WHERE user_id = ?", userId));
    }
}
