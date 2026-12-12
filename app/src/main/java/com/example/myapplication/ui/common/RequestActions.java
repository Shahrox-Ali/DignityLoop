package com.example.myapplication.ui.common;

import android.view.View;

import androidx.fragment.app.FragmentActivity;

import com.example.myapplication.data.RequestDao;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.util.Async;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;

/** Shared confirm-then-act flows for request buttons, used by lists and the detail screen. */
public class RequestActions {

    private final FragmentActivity activity;
    private final View snackbarAnchor;
    private final Runnable onChanged;
    private final RequestDao dao = new RequestDao();

    public RequestActions(FragmentActivity activity, View snackbarAnchor, Runnable onChanged) {
        this.activity = activity;
        this.snackbarAnchor = snackbarAnchor;
        this.onChanged = onChanged;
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

    private void confirm(String title, String message, String positive, Async.Task<String> action,
                         String done) {
        new MaterialAlertDialogBuilder(activity)
                .setTitle(title)
                .setMessage(message)
                .setNegativeButton("Back", null)
                .setPositiveButton(positive, (d, w) -> Async.run(activity, action, error -> {
                    Snackbar.make(snackbarAnchor, error != null ? error : done, Snackbar.LENGTH_LONG).show();
                    onChanged.run();
                }, error -> Snackbar.make(snackbarAnchor, error, Snackbar.LENGTH_LONG).show()))
                .show();
    }
}
