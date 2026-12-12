package com.example.myapplication.data;

import android.content.ContentValues;
import android.content.Context;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import com.example.myapplication.model.User;
import com.example.myapplication.util.PasswordUtils;

/**
 * SQLite schema for DignityLoop: users, donations, requests and notifications.
 */
public class DatabaseHelper extends SQLiteOpenHelper {

    private static final String DB_NAME = "dignityloop.db";
    private static final int DB_VERSION = 1;

    public static final String DEFAULT_ADMIN_EMAIL = "admin@dignityloop.com";
    public static final String DEFAULT_ADMIN_PASSWORD = "Admin@123";

    // Users
    public static final String T_USERS = "users";
    public static final String U_ID = "id";
    public static final String U_NAME = "name";
    public static final String U_EMAIL = "email";
    public static final String U_PHONE = "phone";
    public static final String U_CITY = "city";
    public static final String U_PASSWORD_HASH = "password_hash";
    public static final String U_SALT = "salt";
    public static final String U_ROLE = "role";
    public static final String U_ACTIVE = "is_active";
    public static final String U_CREATED = "created_at";

    // Donations
    public static final String T_DONATIONS = "donations";
    public static final String D_ID = "id";
    public static final String D_DONOR_ID = "donor_id";
    public static final String D_TITLE = "title";
    public static final String D_CATEGORY = "category";
    public static final String D_DESCRIPTION = "description";
    public static final String D_QUANTITY = "quantity";
    public static final String D_AVAILABLE = "available_quantity";
    public static final String D_CONDITION = "item_condition";
    public static final String D_IMAGE = "image_path";
    public static final String D_LOCATION = "location";
    public static final String D_STATUS = "status";
    public static final String D_REPORTS = "report_count";
    public static final String D_CREATED = "created_at";
    public static final String D_UPDATED = "updated_at";

    // Requests
    public static final String T_REQUESTS = "requests";
    public static final String R_ID = "id";
    public static final String R_DONATION_ID = "donation_id";
    public static final String R_RECEIVER_ID = "receiver_id";
    public static final String R_DONOR_ID = "donor_id";
    public static final String R_QUANTITY = "quantity";
    public static final String R_MESSAGE = "message";
    public static final String R_STATUS = "status";
    public static final String R_CREATED = "created_at";
    public static final String R_UPDATED = "updated_at";

    // Notifications
    public static final String T_NOTIFICATIONS = "notifications";
    public static final String N_ID = "id";
    public static final String N_USER_ID = "user_id";
    public static final String N_TITLE = "title";
    public static final String N_MESSAGE = "message";
    public static final String N_READ = "is_read";
    public static final String N_CREATED = "created_at";

    // Reports (one per user per donation)
    public static final String T_REPORTS = "reports";
    public static final String RP_DONATION_ID = "donation_id";
    public static final String RP_USER_ID = "user_id";
    public static final String RP_REASON = "reason";
    public static final String RP_CREATED = "created_at";

    private static DatabaseHelper instance;

    public static synchronized DatabaseHelper getInstance(Context context) {
        if (instance == null) {
            instance = new DatabaseHelper(context.getApplicationContext(), DB_NAME);
        }
        return instance;
    }

    /** Tests only: switch to a fresh, separate database so real app data is untouched. */
    public static synchronized void useFreshDatabaseForTests(Context context, String name) {
        if (instance != null) instance.close();
        context.getApplicationContext().deleteDatabase(name);
        instance = new DatabaseHelper(context.getApplicationContext(), name);
    }

    private DatabaseHelper(Context context, String name) {
        super(context, name, null, DB_VERSION);
    }

    @Override
    public void onConfigure(SQLiteDatabase db) {
        super.onConfigure(db);
        db.setForeignKeyConstraintsEnabled(true);
    }

    @Override
    public void onCreate(SQLiteDatabase db) {
        db.execSQL("CREATE TABLE " + T_USERS + " ("
                + U_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + U_NAME + " TEXT NOT NULL, "
                + U_EMAIL + " TEXT NOT NULL UNIQUE COLLATE NOCASE, "
                + U_PHONE + " TEXT, "
                + U_CITY + " TEXT, "
                + U_PASSWORD_HASH + " TEXT NOT NULL, "
                + U_SALT + " TEXT NOT NULL, "
                + U_ROLE + " TEXT NOT NULL, "
                + U_ACTIVE + " INTEGER NOT NULL DEFAULT 1, "
                + U_CREATED + " INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE " + T_DONATIONS + " ("
                + D_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + D_DONOR_ID + " INTEGER NOT NULL REFERENCES " + T_USERS + "(" + U_ID + ") ON DELETE CASCADE, "
                + D_TITLE + " TEXT NOT NULL, "
                + D_CATEGORY + " TEXT NOT NULL, "
                + D_DESCRIPTION + " TEXT, "
                + D_QUANTITY + " INTEGER NOT NULL, "
                + D_AVAILABLE + " INTEGER NOT NULL, "
                + D_CONDITION + " TEXT NOT NULL, "
                + D_IMAGE + " TEXT, "
                + D_LOCATION + " TEXT, "
                + D_STATUS + " TEXT NOT NULL, "
                + D_REPORTS + " INTEGER NOT NULL DEFAULT 0, "
                + D_CREATED + " INTEGER NOT NULL, "
                + D_UPDATED + " INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE " + T_REQUESTS + " ("
                + R_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + R_DONATION_ID + " INTEGER NOT NULL REFERENCES " + T_DONATIONS + "(" + D_ID + ") ON DELETE CASCADE, "
                + R_RECEIVER_ID + " INTEGER NOT NULL REFERENCES " + T_USERS + "(" + U_ID + ") ON DELETE CASCADE, "
                + R_DONOR_ID + " INTEGER NOT NULL REFERENCES " + T_USERS + "(" + U_ID + ") ON DELETE CASCADE, "
                + R_QUANTITY + " INTEGER NOT NULL, "
                + R_MESSAGE + " TEXT, "
                + R_STATUS + " TEXT NOT NULL, "
                + R_CREATED + " INTEGER NOT NULL, "
                + R_UPDATED + " INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE " + T_NOTIFICATIONS + " ("
                + N_ID + " INTEGER PRIMARY KEY AUTOINCREMENT, "
                + N_USER_ID + " INTEGER NOT NULL REFERENCES " + T_USERS + "(" + U_ID + ") ON DELETE CASCADE, "
                + N_TITLE + " TEXT NOT NULL, "
                + N_MESSAGE + " TEXT NOT NULL, "
                + N_READ + " INTEGER NOT NULL DEFAULT 0, "
                + N_CREATED + " INTEGER NOT NULL)");

        db.execSQL("CREATE TABLE " + T_REPORTS + " ("
                + RP_DONATION_ID + " INTEGER NOT NULL REFERENCES " + T_DONATIONS + "(" + D_ID + ") ON DELETE CASCADE, "
                + RP_USER_ID + " INTEGER NOT NULL REFERENCES " + T_USERS + "(" + U_ID + ") ON DELETE CASCADE, "
                + RP_REASON + " TEXT, "
                + RP_CREATED + " INTEGER NOT NULL, "
                + "PRIMARY KEY (" + RP_DONATION_ID + ", " + RP_USER_ID + "))");

        db.execSQL("CREATE INDEX idx_donations_donor ON " + T_DONATIONS + "(" + D_DONOR_ID + ")");
        db.execSQL("CREATE INDEX idx_requests_receiver ON " + T_REQUESTS + "(" + R_RECEIVER_ID + ")");
        db.execSQL("CREATE INDEX idx_requests_donor ON " + T_REQUESTS + "(" + R_DONOR_ID + ")");
        db.execSQL("CREATE INDEX idx_notifications_user ON " + T_NOTIFICATIONS + "(" + N_USER_ID + ")");

        seedAdmin(db);
    }

    private void seedAdmin(SQLiteDatabase db) {
        String salt = PasswordUtils.generateSalt();
        ContentValues cv = new ContentValues();
        cv.put(U_NAME, "DignityLoop Admin");
        cv.put(U_EMAIL, DEFAULT_ADMIN_EMAIL);
        cv.put(U_PHONE, "");
        cv.put(U_CITY, "");
        cv.put(U_SALT, salt);
        cv.put(U_PASSWORD_HASH, PasswordUtils.hash(DEFAULT_ADMIN_PASSWORD, salt));
        cv.put(U_ROLE, User.ROLE_ADMIN);
        cv.put(U_ACTIVE, 1);
        cv.put(U_CREATED, System.currentTimeMillis());
        db.insert(T_USERS, null, cv);
    }

    @Override
    public void onUpgrade(SQLiteDatabase db, int oldVersion, int newVersion) {
        // Version 1 is the first schema. Add migrations here when DB_VERSION increases.
    }
}
