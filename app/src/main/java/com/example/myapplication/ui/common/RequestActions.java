package com.example.myapplication.ui.common;

import android.view.View;

import androidx.fragment.app.Fragment;

import com.example.myapplication.data.RequestDao;
import com.example.myapplication.model.DonationRequest;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

/** Shared confirm-then-act flows for request buttons, used by lists and the detail screen. */
public class RequestActions {

    private final android.content.Context context;
    private final View snackbarAnchor;
    private final Runnable onChanged;
    private final RequestDao dao;

    public RequestActions(Fragment fragment, View snackbarAnchor, Runnable onChanged) {
        this(fragment.requireContext(), snackbarAnchor, onChanged);
    }

    public RequestActions(android.content.Context context, View snackbarAnchor, Runnable onChanged) {
        this.context = context;
        this.snackbarAnchor = snackbarAnchor;
        this.onChanged = onChanged;
        this.dao = new RequestDao(context);
    }

    public void approve(DonationRequest r) {
        confirm("Approve request?",
                "Give " + r.quantity + " × \"" + r.donationTitle + "\" to " + r.receiverName
                        + ". These units will be reserved for them.",
                "Approve", () -> dao.approve(r.id), "Request approved");
    }

    public void reject(DonationRequest r) {
        confirm("Decline request?", r.receiverName + " will be notified.",
                "Decline", () -> dao.reject(r.id), "Request declined");
    }

    public void complete(DonationRequest r) {
        confirm("Mark as handed over?",
                "Confirm that " + r.receiverName + " received " + r.quantity + " × \""
                        + r.donationTitle + "\". This counts as a successful donation.",
                "Confirm", () -> dao.complete(r.id), "Donation completed. Thank you!");
    }

    public void cancel(DonationRequest r) {
        confirm("Cancel request?", "The donor will be notified that you no longer need this item.",
                "Cancel request", () -> dao.cancel(r.id), "Request cancelled");
    }

    private interface Action {
        String run();
    }

    private void confirm(String title, String message, String positive, Action action, String done) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Back", null)
                .setPositiveButton(positive, (d, w) -> {
                    String error = action.run();
                    Snackbar.make(snackbarAnchor, error != null ? error : done,
                            Snackbar.LENGTH_LONG).show();
                    onChanged.run();
                })
                .show();
    }
}
