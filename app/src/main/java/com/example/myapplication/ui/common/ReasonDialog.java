package com.example.myapplication.ui.common;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;

import androidx.appcompat.app.AlertDialog;

import com.example.myapplication.R;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;

import java.util.function.Consumer;

/** Asks for a short reason (reporting or removing a listing). */
public final class ReasonDialog {
    private ReasonDialog() {}

    public static void show(Context context, String title, String message, String positive,
                            Consumer<String> onReason) {
        View form = LayoutInflater.from(context).inflate(R.layout.dialog_reason, null);
        TextInputLayout til = form.findViewById(R.id.tilReason);
        AlertDialog dialog = new MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setMessage(message)
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(positive, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = UiUtils.text(til).trim();
            if (!UiUtils.check(til, reason.length() < 5 ? "Please give a short reason" : null)) return;
            dialog.dismiss();
            onReason.accept(reason);
        });
    }
}
