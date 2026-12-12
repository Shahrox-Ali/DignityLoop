package com.example.myapplication.data;

import com.example.myapplication.model.User;
import com.example.myapplication.util.PasswordUtils;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Users in the online database. All methods block: call them through Async. */
public class UserDao {

    /** Result of a login attempt. */
    public static class LoginResult {
        public final User user;
        public final String error;

        LoginResult(User user, String error) {
            this.user = user;
            this.error = error;
        }
    }

    public boolean emailExists(String email) throws SQLException {
        return Db.query(c -> Db.count(c, "SELECT COUNT(*) FROM users WHERE email = ?",
                normalise(email)) > 0);
    }

    /** @return new user id, or -1 if the email is taken. */
    public long register(String name, String email, String phone, String city,
                         String password, String role) throws SQLException {
        String salt = PasswordUtils.generateSalt();
        String hash = PasswordUtils.hash(password, salt);
        return Db.query(c -> {
            if (Db.count(c, "SELECT COUNT(*) FROM users WHERE email = ?", normalise(email)) > 0) {
                return -1L;
            }
            try {
                return Db.insert(c, "INSERT INTO users (name, email, phone, city, password_hash, salt, "
                                + "role, is_active, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, 1, ?)",
                        name.trim(), normalise(email), phone.trim(), city.trim(), hash, salt, role,
                        System.currentTimeMillis());
            } catch (SQLException e) {
                if (e.getErrorCode() == 1062) return -1L; // duplicate email (race)
                throw e;
            }
        });
    }

    public LoginResult login(String email, String password) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE email = ?")) {
                ps.setString(1, normalise(email));
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return new LoginResult(null, "No account found with this email");
                    if (!PasswordUtils.verify(password, rs.getString("salt"), rs.getString("password_hash"))) {
                        return new LoginResult(null, "Incorrect password");
                    }
                    User u = fromRow(rs);
                    if (!u.active) {
                        return new LoginResult(null, "This account has been deactivated by an admin");
                    }
                    return new LoginResult(u, null);
                }
            }
        });
    }

    public User getById(long id) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT * FROM users WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? fromRow(rs) : null;
                }
            }
        });
    }

    public boolean updateProfile(long id, String name, String phone, String city) throws SQLException {
        return Db.query(c -> Db.update(c, "UPDATE users SET name = ?, phone = ?, city = ? WHERE id = ?",
                name.trim(), phone.trim(), city.trim(), id) == 1);
    }

    /** @return null on success, or an error message. */
    public String changePassword(long id, String current, String newPassword) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT salt, password_hash FROM users WHERE id = ?")) {
                ps.setLong(1, id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) return "User not found";
                    if (!PasswordUtils.verify(current, rs.getString(1), rs.getString(2))) {
                        return "Current password is incorrect";
                    }
                }
            }
            String salt = PasswordUtils.generateSalt();
            Db.update(c, "UPDATE users SET salt = ?, password_hash = ? WHERE id = ?",
                    salt, PasswordUtils.hash(newPassword, salt), id);
            return null;
        });
    }

    /** All non-admin users, newest first, optionally filtered by name/email. */
    public List<User> getAllUsers(String query) throws SQLException {
        return Db.query(c -> {
            String sql = "SELECT * FROM users WHERE role != ?";
            boolean filter = query != null && !query.trim().isEmpty();
            if (filter) sql += " AND (LOWER(name) LIKE ? OR email LIKE ?)";
            sql += " ORDER BY created_at DESC";
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                ps.setString(1, User.ROLE_ADMIN);
                if (filter) {
                    String like = "%" + query.trim().toLowerCase() + "%";
                    ps.setString(2, like);
                    ps.setString(3, like);
                }
                List<User> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) list.add(fromRow(rs));
                }
                return list;
            }
        });
    }

    public void setActive(long id, boolean active) throws SQLException {
        Db.query(c -> Db.update(c, "UPDATE users SET is_active = ? WHERE id = ?", active ? 1 : 0, id));
    }

    /** Deletes the user with their listings, photos, requests, reports and notifications. */
    public void delete(long id) throws SQLException {
        Db.tx(c -> {
            Db.update(c, "DELETE FROM donation_images WHERE donation_id IN (SELECT id FROM donations WHERE donor_id = ?)", id);
            Db.update(c, "DELETE FROM reports WHERE user_id = ? OR donation_id IN (SELECT id FROM donations WHERE donor_id = ?)", id, id);
            Db.update(c, "DELETE FROM requests WHERE receiver_id = ? OR donor_id = ?", id, id);
            Db.update(c, "DELETE FROM donations WHERE donor_id = ?", id);
            Db.update(c, "DELETE FROM notifications WHERE user_id = ?", id);
            return Db.update(c, "DELETE FROM users WHERE id = ?", id);
        });
    }

    public int countByRole(String role) throws SQLException {
        return Db.query(c -> (int) Db.count(c, "SELECT COUNT(*) FROM users WHERE role = ?", role));
    }

    private static String normalise(String email) {
        return email.trim().toLowerCase();
    }

    static User fromRow(ResultSet rs) throws SQLException {
        User u = new User();
        u.id = rs.getLong("id");
        u.name = rs.getString("name");
        u.email = rs.getString("email");
        u.phone = rs.getString("phone");
        u.city = rs.getString("city");
        u.role = rs.getString("role");
        u.active = rs.getInt("is_active") == 1;
        u.createdAt = rs.getLong("created_at");
        return u;
    }
}
