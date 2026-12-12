package com.example.myapplication.util;

import android.content.Context;
import android.content.SharedPreferences;

/** Keeps the logged-in user id and role in SharedPreferences. */
public class SessionManager {

    private static final String PREFS = "dignityloop_session";
    private static final String KEY_USER_ID = "user_id";
    private static final String KEY_ROLE = "role";
    private static final String KEY_NAME = "name";
    private static final String KEY_LAST_EMAIL = "last_email";

    private final SharedPreferences prefs;

    public SessionManager(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public void login(long userId, String role, String name, String email) {
        prefs.edit()
                .putLong(KEY_USER_ID, userId)
                .putString(KEY_ROLE, role)
                .putString(KEY_NAME, name)
                .putString(KEY_LAST_EMAIL, email)
                .apply();
    }

    public void updateName(String name) {
        prefs.edit().putString(KEY_NAME, name).apply();
    }

    public void logout() {
        prefs.edit().remove(KEY_USER_ID).remove(KEY_ROLE).remove(KEY_NAME).apply();
    }

    public boolean isLoggedIn() {
        return prefs.getLong(KEY_USER_ID, -1) > 0;
    }

    public long getUserId() {
        return prefs.getLong(KEY_USER_ID, -1);
    }

    public String getRole() {
        return prefs.getString(KEY_ROLE, "");
    }

    public String getName() {
        return prefs.getString(KEY_NAME, "");
    }

    public String getLastEmail() {
        return prefs.getString(KEY_LAST_EMAIL, "");
    }
}
