package com.example.myapplication.data;

import static com.example.myapplication.data.DatabaseHelper.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.myapplication.model.User;
import com.example.myapplication.util.PasswordUtils;

import java.util.ArrayList;
import java.util.List;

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

    private final DatabaseHelper helper;

    public UserDao(Context context) {
        helper = DatabaseHelper.getInstance(context);
    }

    public boolean emailExists(String email) {
        try (Cursor c = helper.getReadableDatabase().query(T_USERS, new String[]{U_ID},
                U_EMAIL + " = ? COLLATE NOCASE", new String[]{email.trim()}, null, null, null)) {
            return c.moveToFirst();
        }
    }

    /** @return new user id, or -1 if the email is taken. */
    public long register(String name, String email, String phone, String city,
                         String password, String role) {
        if (emailExists(email)) return -1;
        String salt = PasswordUtils.generateSalt();
        ContentValues cv = new ContentValues();
        cv.put(U_NAME, name.trim());
        cv.put(U_EMAIL, email.trim().toLowerCase());
        cv.put(U_PHONE, phone.trim());
        cv.put(U_CITY, city.trim());
        cv.put(U_SALT, salt);
        cv.put(U_PASSWORD_HASH, PasswordUtils.hash(password, salt));
        cv.put(U_ROLE, role);
        cv.put(U_ACTIVE, 1);
        cv.put(U_CREATED, System.currentTimeMillis());
        return helper.getWritableDatabase().insert(T_USERS, null, cv);
    }

    public LoginResult login(String email, String password) {
        try (Cursor c = helper.getReadableDatabase().query(T_USERS, null,
                U_EMAIL + " = ? COLLATE NOCASE", new String[]{email.trim()}, null, null, null)) {
            if (!c.moveToFirst()) return new LoginResult(null, "No account found with this email");
            String salt = c.getString(c.getColumnIndexOrThrow(U_SALT));
            String hash = c.getString(c.getColumnIndexOrThrow(U_PASSWORD_HASH));
            if (!PasswordUtils.verify(password, salt, hash)) {
                return new LoginResult(null, "Incorrect password");
            }
            User u = fromCursor(c);
            if (!u.active) {
                return new LoginResult(null, "This account has been deactivated by an admin");
            }
            return new LoginResult(u, null);
        }
    }

    public User getById(long id) {
        try (Cursor c = helper.getReadableDatabase().query(T_USERS, null,
                U_ID + " = ?", new String[]{String.valueOf(id)}, null, null, null)) {
            return c.moveToFirst() ? fromCursor(c) : null;
        }
    }

    public boolean updateProfile(long id, String name, String phone, String city) {
        ContentValues cv = new ContentValues();
        cv.put(U_NAME, name.trim());
        cv.put(U_PHONE, phone.trim());
        cv.put(U_CITY, city.trim());
        return helper.getWritableDatabase().update(T_USERS, cv, U_ID + " = ?",
                new String[]{String.valueOf(id)}) == 1;
    }

    /** @return null on success, or an error message. */
    public String changePassword(long id, String current, String newPassword) {
        SQLiteDatabase db = helper.getWritableDatabase();
        try (Cursor c = db.query(T_USERS, new String[]{U_SALT, U_PASSWORD_HASH},
                U_ID + " = ?", new String[]{String.valueOf(id)}, null, null, null)) {
            if (!c.moveToFirst()) return "User not found";
            if (!PasswordUtils.verify(current, c.getString(0), c.getString(1))) {
                return "Current password is incorrect";
            }
        }
        String salt = PasswordUtils.generateSalt();
        ContentValues cv = new ContentValues();
        cv.put(U_SALT, salt);
        cv.put(U_PASSWORD_HASH, PasswordUtils.hash(newPassword, salt));
        db.update(T_USERS, cv, U_ID + " = ?", new String[]{String.valueOf(id)});
        return null;
    }

    /** All non-admin users, newest first, optionally filtered by name/email. */
    public List<User> getAllUsers(String query) {
        List<User> list = new ArrayList<>();
        String sel = U_ROLE + " != ?";
        List<String> args = new ArrayList<>();
        args.add(User.ROLE_ADMIN);
        if (query != null && !query.trim().isEmpty()) {
            sel += " AND (" + U_NAME + " LIKE ? OR " + U_EMAIL + " LIKE ?)";
            String like = "%" + query.trim() + "%";
            args.add(like);
            args.add(like);
        }
        try (Cursor c = helper.getReadableDatabase().query(T_USERS, null, sel,
                args.toArray(new String[0]), null, null, U_CREATED + " DESC")) {
            while (c.moveToNext()) list.add(fromCursor(c));
        }
        return list;
    }

    public void setActive(long id, boolean active) {
        ContentValues cv = new ContentValues();
        cv.put(U_ACTIVE, active ? 1 : 0);
        helper.getWritableDatabase().update(T_USERS, cv, U_ID + " = ?",
                new String[]{String.valueOf(id)});
    }

    /** Deletes the user; their donations, requests and notifications cascade. */
    public void delete(long id) {
        helper.getWritableDatabase().delete(T_USERS, U_ID + " = ?",
                new String[]{String.valueOf(id)});
    }

    public int countByRole(String role) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM " + T_USERS + " WHERE " + U_ROLE + " = ?",
                new String[]{role})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    static User fromCursor(Cursor c) {
        User u = new User();
        u.id = c.getLong(c.getColumnIndexOrThrow(U_ID));
        u.name = c.getString(c.getColumnIndexOrThrow(U_NAME));
        u.email = c.getString(c.getColumnIndexOrThrow(U_EMAIL));
        u.phone = c.getString(c.getColumnIndexOrThrow(U_PHONE));
        u.city = c.getString(c.getColumnIndexOrThrow(U_CITY));
        u.role = c.getString(c.getColumnIndexOrThrow(U_ROLE));
        u.active = c.getInt(c.getColumnIndexOrThrow(U_ACTIVE)) == 1;
        u.createdAt = c.getLong(c.getColumnIndexOrThrow(U_CREATED));
        return u;
    }
}
