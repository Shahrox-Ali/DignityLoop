package com.example.myapplication.data;

import static com.example.myapplication.data.DatabaseHelper.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.myapplication.model.AppNotification;

import java.util.ArrayList;
import java.util.List;

public class NotificationDao {

    private final DatabaseHelper helper;

    public NotificationDao(Context context) {
        helper = DatabaseHelper.getInstance(context);
    }

    public void notify(long userId, String title, String message) {
        insert(helper.getWritableDatabase(), userId, title, message);
    }

    /** Insert using an existing (possibly in-transaction) database handle. */
    static void insert(SQLiteDatabase db, long userId, String title, String message) {
        ContentValues cv = new ContentValues();
        cv.put(N_USER_ID, userId);
        cv.put(N_TITLE, title);
        cv.put(N_MESSAGE, message);
        cv.put(N_READ, 0);
        cv.put(N_CREATED, System.currentTimeMillis());
        db.insert(T_NOTIFICATIONS, null, cv);
    }

    public List<AppNotification> getForUser(long userId) {
        List<AppNotification> list = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().query(T_NOTIFICATIONS, null,
                N_USER_ID + " = ?", new String[]{String.valueOf(userId)},
                null, null, N_CREATED + " DESC, " + N_ID + " DESC")) {
            while (c.moveToNext()) {
                AppNotification n = new AppNotification();
                n.id = c.getLong(c.getColumnIndexOrThrow(N_ID));
                n.userId = c.getLong(c.getColumnIndexOrThrow(N_USER_ID));
                n.title = c.getString(c.getColumnIndexOrThrow(N_TITLE));
                n.message = c.getString(c.getColumnIndexOrThrow(N_MESSAGE));
                n.read = c.getInt(c.getColumnIndexOrThrow(N_READ)) == 1;
                n.createdAt = c.getLong(c.getColumnIndexOrThrow(N_CREATED));
                list.add(n);
            }
        }
        return list;
    }

    public int unreadCount(long userId) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                "SELECT COUNT(*) FROM " + T_NOTIFICATIONS + " WHERE " + N_USER_ID + " = ? AND "
                        + N_READ + " = 0", new String[]{String.valueOf(userId)})) {
            return c.moveToFirst() ? c.getInt(0) : 0;
        }
    }

    public void markAllRead(long userId) {
        ContentValues cv = new ContentValues();
        cv.put(N_READ, 1);
        helper.getWritableDatabase().update(T_NOTIFICATIONS, cv, N_USER_ID + " = ?",
                new String[]{String.valueOf(userId)});
    }

    public void clearAll(long userId) {
        helper.getWritableDatabase().delete(T_NOTIFICATIONS, N_USER_ID + " = ?",
                new String[]{String.valueOf(userId)});
    }
}
