package com.example.myapplication.util;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;

import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import com.example.myapplication.R;
import com.example.myapplication.ui.main.NotificationsActivity;

/**
 * System notifications. Everything is stored locally, so the app tells the user about
 * unread in-app notifications (new requests, approvals...) when they open it.
 */
public final class NotificationHelper {

    private static final String CHANNEL_ID = "donation_updates";
    private static final int SUMMARY_ID = 1001;

    private NotificationHelper() {}

    public static void showUnreadSummary(Context context, int unread) {
        if (unread <= 0) return;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            return;
        }
        createChannel(context);
        Intent open = new Intent(context, NotificationsActivity.class);
        PendingIntent pi = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder b = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notifications)
                .setContentTitle("DignityLoop")
                .setContentText("You have " + unread + " new update" + (unread == 1 ? "" : "s"))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT);
        try {
            NotificationManagerCompat.from(context).notify(SUMMARY_ID, b.build());
        } catch (SecurityException ignored) {
            // Permission revoked between the check and the call.
        }
    }

    private static void createChannel(Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "Donation updates",
                    NotificationManager.IMPORTANCE_DEFAULT);
            ch.setDescription("Requests, approvals and completed donations");
            context.getSystemService(NotificationManager.class).createNotificationChannel(ch);
        }
    }
}
