package com.example.myapplication.ui.donation;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.common.ReasonDialog;
import com.example.myapplication.ui.common.RequestActions;
import com.example.myapplication.ui.common.RequestAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.Formats;
import com.example.myapplication.util.ImageUtils;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Validator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

import java.util.List;

/**
 * Item details. What the screen offers depends on who is looking:
 * receivers request or report, the owner edits and handles requests, admins moderate.
 */
public class DonationDetailActivity extends AppCompatActivity {

    private static final String EXTRA_ID = "donation_id";

    public static Intent intent(Context c, long donationId) {
        return new Intent(c, DonationDetailActivity.class).putExtra(EXTRA_ID, donationId);
    }

    private long donationId;
    private SessionManager session;
    private DonationDao donationDao;
    private RequestDao requestDao;
    private RequestActions actions;
    private View root;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_donation_detail);
        root = findViewById(R.id.root);
        UiUtils.setupEdgeToEdge(this, root, findViewById(R.id.toolbar), true);
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar), "Item details", true);

        donationId = getIntent().getLongExtra(EXTRA_ID, -1);
        session = new SessionManager(this);
        donationDao = new DonationDao();
        requestDao = new RequestDao();
        actions = new RequestActions(this, root, this::bind);

        RecyclerView rv = findViewById(R.id.rvRequests);
        rv.setLayoutManager(new LinearLayoutManager(this));

        findViewById(R.id.btnRequest).setOnClickListener(v -> showRequestDialog());
        findViewById(R.id.btnReport).setOnClickListener(v -> report());
        findViewById(R.id.btnEdit).setOnClickListener(v ->
                startActivity(AddEditDonationActivity.editIntent(this, donationId)));
        findViewById(R.id.btnDelete).setOnClickListener(v -> confirmDelete());
        findViewById(R.id.btnRemove).setOnClickListener(v -> adminRemove());
        findViewById(R.id.btnDismissReports).setOnClickListener(v -> adminDismissOrRestore());
    }

    @Override
    protected void onResume() {
        super.onResume();
        bind();
    }

    /** Everything the screen needs, loaded together in the background. */
    private static class Data {
        Donation d;
        DonationRequest mine;
        List<String> reasons;
        List<DonationRequest> requests;
    }

    private Donation current;

    private void bind() {
        long me = session.getUserId();
        String role = session.getRole();
        Async.run(this, () -> {
            Data x = new Data();
            x.d = donationDao.getById(donationId);
            if (x.d == null) return x;
            boolean isOwner = x.d.donorId == me;
            boolean isAdmin = User.ROLE_ADMIN.equals(role);
            if (User.ROLE_RECEIVER.equals(role)) x.mine = requestDao.getActiveRequestFor(x.d.id, me);
            if (isAdmin) x.reasons = donationDao.getReportReasons(x.d.id);
            if (isOwner || isAdmin) x.requests = requestDao.getForDonation(x.d.id);
            return x;
        }, this::show);
    }

    private void show(Data x) {
        Donation d = x.d;
        if (d == null) {
            Toast.makeText(this, "This listing no longer exists", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        boolean first = current == null;
        current = d;
        if (first) {
            android.view.ViewGroup g = (android.view.ViewGroup) root;
            View content = g.getChildAt(g.getChildCount() - 1);
            if (content != null) {
                content.setAlpha(0f);
                content.setTranslationY(40f);
                content.animate().alpha(1f).translationY(0f).setDuration(350).start();
            }
        }
        long me = session.getUserId();
        String role = session.getRole();
        boolean isOwner = d.donorId == me;
        boolean isAdmin = User.ROLE_ADMIN.equals(role);
        boolean isReceiver = User.ROLE_RECEIVER.equals(role);
        boolean removed = Donation.STATUS_REMOVED.equals(d.status);

        ImageView image = findViewById(R.id.ivImage);
        ImageUtils.loadDonationPhoto(image, d.id, d.hasImage, d.updatedAt, false);
        ((TextView) findViewById(R.id.tvTitle)).setText(d.title);
        ((TextView) findViewById(R.id.tvMeta)).setText(d.category + " · " + d.condition);
        UiUtils.styleDonationStatus(findViewById(R.id.tvStatus), d);
        ((TextView) findViewById(R.id.tvDonor)).setText("Donated by " + d.donorName);
        TextView location = findViewById(R.id.tvLocation);
        boolean hasLocation = d.location != null && !d.location.isEmpty();
        location.setVisibility(hasLocation ? View.VISIBLE : View.GONE);
        location.setText("Pickup: " + d.location);
        ((TextView) findViewById(R.id.tvPosted)).setText("Posted " + Formats.relative(d.createdAt)
                + (d.updatedAt - d.createdAt > 60_000 ? " · edited " + Formats.relative(d.updatedAt) : ""));
        ((TextView) findViewById(R.id.tvDescription)).setText(d.description);

        // Receiver
        DonationRequest mine = x.mine;
        View cardMine = findViewById(R.id.cardMyRequest);
        cardMine.setVisibility(mine != null ? View.VISIBLE : View.GONE);
        if (mine != null) {
            String text;
            if (DonationRequest.STATUS_PENDING.equals(mine.status)) {
                text = "You requested " + mine.quantity + ". Waiting for the donor to respond.";
            } else {
                text = "Your request for " + mine.quantity + " was approved!"
                        + (mine.donorPhone != null && !mine.donorPhone.isEmpty()
                        ? " Contact the donor at " + mine.donorPhone + " to arrange pickup." : "");
            }
            ((TextView) findViewById(R.id.tvMyRequest)).setText(text);
            View cancel = findViewById(R.id.btnCancelRequest);
            cancel.setVisibility(DonationRequest.STATUS_PENDING.equals(mine.status) ? View.VISIBLE : View.GONE);
            cancel.setOnClickListener(v -> actions.cancel(mine));
        }
        findViewById(R.id.btnRequest).setVisibility(
                isReceiver && mine == null && d.isAvailable() ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnReport).setVisibility(
                !isOwner && !isAdmin && !removed ? View.VISIBLE : View.GONE);

        // Owner
        findViewById(R.id.ownerActions).setVisibility(isOwner ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnEdit).setVisibility(isOwner && !removed ? View.VISIBLE : View.GONE);

        // Admin
        View adminCard = findViewById(R.id.cardAdmin);
        adminCard.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        if (isAdmin) {
            List<String> reasons = x.reasons;
            StringBuilder sb = new StringBuilder();
            if (removed) sb.append("This listing is removed and hidden from receivers.\n");
            if (reasons.isEmpty()) {
                sb.append("No reports.");
            } else {
                sb.append(reasons.size()).append(reasons.size() == 1 ? " report:" : " reports:");
                for (String r : reasons) sb.append("\n• ").append(r);
            }
            ((TextView) findViewById(R.id.tvReports)).setText(sb.toString());
            ((TextView) findViewById(R.id.btnDismissReports)).setText(removed ? "Restore" : "Keep listing");
            findViewById(R.id.btnDismissReports).setVisibility(
                    removed || !reasons.isEmpty() ? View.VISIBLE : View.GONE);
            findViewById(R.id.btnRemove).setVisibility(removed ? View.GONE : View.VISIBLE);
        }

        // Requests list for owner and admin
        boolean showRequests = isOwner || isAdmin;
        List<DonationRequest> requests = x.requests;
        findViewById(R.id.tvRequestsTitle).setVisibility(showRequests ? View.VISIBLE : View.GONE);
        findViewById(R.id.tvNoRequests).setVisibility(
                showRequests && requests.isEmpty() ? View.VISIBLE : View.GONE);
        findViewById(R.id.rvRequests).setVisibility(
                showRequests && !requests.isEmpty() ? View.VISIBLE : View.GONE);
        if (showRequests) {
            // Admins see the list read-only; owners get approve/reject buttons.
            RequestAdapter adapter = isOwner
                    ? new RequestAdapter(RequestAdapter.Mode.DONOR, ownerListener())
                    : new RequestAdapter(RequestAdapter.Mode.ADMIN_READONLY, new RequestAdapter.Listener() {});
            ((RecyclerView) findViewById(R.id.rvRequests)).setAdapter(adapter);
            adapter.submit(requests);
        }
    }

    private RequestAdapter.Listener ownerListener() {
        return new RequestAdapter.Listener() {
            @Override public void onApprove(DonationRequest r) { actions.approve(r); }
            @Override public void onReject(DonationRequest r) { actions.reject(r); }
            @Override public void onComplete(DonationRequest r) { actions.complete(r); }
        };
    }

    private void showRequestDialog() {
        Donation d = current;
        if (d == null || !d.isAvailable()) {
            bind();
            return;
        }
        View form = getLayoutInflater().inflate(R.layout.dialog_request, null);
        TextInputLayout qty = form.findViewById(R.id.tilQuantity);
        TextInputLayout msg = form.findViewById(R.id.tilMessage);
        qty.setHelperText(d.availableQuantity + " available");

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Request \"" + d.title + "\"")
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton("Send request", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String q = UiUtils.text(qty).trim();
            if (!UiUtils.check(qty, Validator.quantity(q, 1, d.availableQuantity))) return;
            String message = UiUtils.text(msg);
            v.setEnabled(false);
            Async.run(this, () -> requestDao.create(d.id, session.getUserId(), Integer.parseInt(q), message),
                    error -> {
                        v.setEnabled(true);
                        if (error != null) {
                            UiUtils.check(qty, error);
                            return;
                        }
                        dialog.dismiss();
                        Snackbar.make(root, "Request sent. The donor will be notified.", Snackbar.LENGTH_LONG).show();
                        bind();
                    }, error -> {
                        v.setEnabled(true);
                        UiUtils.check(qty, error);
                    });
        });
    }

    private void report() {
        ReasonDialog.show(this, "Report listing",
                "Tell the admin what's wrong, e.g. damaged item, selling, or inappropriate content.",
                "Report", reason -> {
                    Async.run(this, () -> donationDao.report(donationId, session.getUserId(), reason),
                            ok -> Snackbar.make(root, ok ? "Thanks. An admin will review this listing."
                                    : "You've already reported this listing.", Snackbar.LENGTH_LONG).show());
                });
    }

    private void confirmDelete() {
        Donation d = current;
        if (d == null) return;
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete listing?")
                .setMessage("\"" + d.title + "\" will be removed. Receivers with pending requests will be notified.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dlg, w) -> Async.run(this,
                        () -> donationDao.delete(d.id), error -> {
                    if (error != null) {
                        new MaterialAlertDialogBuilder(this)
                                .setTitle("Can't delete")
                                .setMessage(error)
                                .setPositiveButton("OK", null)
                                .show();
                    } else {
                        Toast.makeText(this, "Listing deleted", Toast.LENGTH_SHORT).show();
                        finish();
                    }
                }))
                .show();
    }

    private void adminRemove() {
        ReasonDialog.show(this, "Remove listing",
                "The listing will be hidden, pending requests closed, and the donor told why.",
                "Remove", reason -> {
                    Async.run(this, () -> {
                        donationDao.removeByAdmin(donationId, reason);
                        return true;
                    }, ok -> {
                        Snackbar.make(root, "Listing removed", Snackbar.LENGTH_SHORT).show();
                        bind();
                    });
                });
    }

    private void adminDismissOrRestore() {
        Donation d = current;
        if (d == null) return;
        boolean restore = Donation.STATUS_REMOVED.equals(d.status);
        Async.run(this, () -> {
            if (restore) donationDao.restoreByAdmin(d.id);
            else donationDao.dismissReports(d.id);
            return true;
        }, ok -> {
            Snackbar.make(root, restore ? "Listing restored" : "Reports cleared", Snackbar.LENGTH_SHORT).show();
            bind();
        });
    }
}
