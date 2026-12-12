package com.example.myapplication.ui.auth;

import android.app.Activity;
import android.content.Intent;

import com.example.myapplication.model.User;
import com.example.myapplication.ui.admin.AdminActivity;
import com.example.myapplication.ui.main.MainActivity;
import com.example.myapplication.util.SessionManager;

public final class Navigator {
    private Navigator() {}

    /** Opens the right home screen for the role and clears the back stack. */
    public static void openHome(Activity from, String role) {
        Class<?> target = User.ROLE_ADMIN.equals(role) ? AdminActivity.class : MainActivity.class;
        Intent i = new Intent(from, target);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        from.startActivity(i);
    }

    public static void logout(Activity from) {
        new SessionManager(from).logout();
        Intent i = new Intent(from, LoginActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        from.startActivity(i);
    }
}
