package com.example.myapplication.ui.common;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.util.Formats;
import com.example.myapplication.util.ImageUtils;
import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.List;

/**
 * One adapter for every request list. The mode decides which person is shown
 * and which actions are offered.
 */
public class RequestAdapter extends RecyclerView.Adapter<RequestAdapter.VH> {

    public enum Mode {
        /** Receiver's own requests: can cancel pending ones. */
        RECEIVER,
        /** Requests on a donor's items: approve / reject / mark handed over. */
        DONOR,
        /** Admin overview: can delete. */
        ADMIN,
        /** Admin looking at one listing's requests: no actions. */
        ADMIN_READONLY,
        /** Read-only completed donations for a user. */
        HISTORY
    }

    public interface Listener {
        default void onOpen(DonationRequest r) {}

        default void onApprove(DonationRequest r) {}

        default void onReject(DonationRequest r) {}

        default void onComplete(DonationRequest r) {}

        default void onCancel(DonationRequest r) {}

        default void onDelete(DonationRequest r) {}
    }

    private final List<DonationRequest> items = new ArrayList<>();
    private final Mode mode;
    private final Listener listener;
    private long viewerId = -1;

    public RequestAdapter(Mode mode, Listener listener) {
        this.mode = mode;
        this.listener = listener;
    }

    /** For HISTORY mode: whose history it is, to word "given" vs "received". */
    public void setViewerId(long viewerId) {
        this.viewerId = viewerId;
    }

    public void submit(List<DonationRequest> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_request, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        DonationRequest r = items.get(position);
        h.title.setText(r.donationTitle);
        UiUtils.styleRequestStatus(h.status, r.status);
        ImageUtils.loadDonationPhoto(h.image, r.donationId, r.donationHasImage, r.donationUpdatedAt, true);

        String qty = r.quantity + (r.quantity == 1 ? " item" : " items");
        String when = Formats.relative(r.updatedAt);
        h.contact.setVisibility(View.GONE);
        switch (mode) {
            case RECEIVER:
                h.sub.setText(qty + " from " + r.donorName + " · " + when);
                if (DonationRequest.STATUS_APPROVED.equals(r.status) && !isEmpty(r.donorPhone)) {
                    h.contact.setVisibility(View.VISIBLE);
                    h.contact.setText("Contact donor: " + r.donorPhone);
                }
                break;
            case DONOR:
                h.sub.setText(r.receiverName + " asked for " + qty + " · " + when);
                if (DonationRequest.STATUS_APPROVED.equals(r.status) && !isEmpty(r.receiverPhone)) {
                    h.contact.setVisibility(View.VISIBLE);
                    h.contact.setText("Contact receiver: " + r.receiverPhone);
                }
                break;
            case HISTORY:
                boolean gave = r.donorId == viewerId;
                h.sub.setText((gave ? "Given to " + r.receiverName : "Received from " + r.donorName)
                        + " · " + qty + " · " + Formats.date(r.updatedAt));
                break;
            default:
                h.sub.setText(r.receiverName + " ← " + r.donorName + " · " + qty + " · " + when);
        }

        boolean showMessage = mode != Mode.HISTORY && !isEmpty(r.message);
        h.message.setVisibility(showMessage ? View.VISIBLE : View.GONE);
        if (showMessage) h.message.setText("“" + r.message + "”");

        bindActions(h, r);
        h.itemView.setOnClickListener(v -> listener.onOpen(r));
    }

    private void bindActions(VH h, DonationRequest r) {
        h.actions.setVisibility(View.GONE);
        h.secondary.setVisibility(View.GONE);
        h.primary.setVisibility(View.GONE);
        switch (mode) {
            case DONOR:
                if (DonationRequest.STATUS_PENDING.equals(r.status)) {
                    show(h.secondary, "Reject", v -> listener.onReject(r));
                    show(h.primary, "Approve", v -> listener.onApprove(r));
                } else if (DonationRequest.STATUS_APPROVED.equals(r.status)) {
                    show(h.primary, "Mark as handed over", v -> listener.onComplete(r));
                }
                break;
            case RECEIVER:
                if (DonationRequest.STATUS_PENDING.equals(r.status)) {
                    show(h.secondary, "Cancel request", v -> listener.onCancel(r));
                }
                break;
            case ADMIN:
                show(h.secondary, "Delete", v -> listener.onDelete(r));
                break;
            default:
                break;
        }
        if (h.primary.getVisibility() == View.VISIBLE || h.secondary.getVisibility() == View.VISIBLE) {
            h.actions.setVisibility(View.VISIBLE);
        }
    }

    private static void show(MaterialButton b, String label, View.OnClickListener l) {
        b.setVisibility(View.VISIBLE);
        b.setText(label);
        b.setOnClickListener(l);
    }

    private static boolean isEmpty(String s) {
        return s == null || s.trim().isEmpty();
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView title, status, sub, contact, message;
        final View actions;
        final MaterialButton primary, secondary;

        VH(View v) {
            super(v);
            image = v.findViewById(R.id.ivImage);
            title = v.findViewById(R.id.tvTitle);
            status = v.findViewById(R.id.tvStatus);
            sub = v.findViewById(R.id.tvSub);
            contact = v.findViewById(R.id.tvContact);
            message = v.findViewById(R.id.tvMessage);
            actions = v.findViewById(R.id.actions);
            primary = v.findViewById(R.id.btnPrimary);
            secondary = v.findViewById(R.id.btnSecondary);
        }
    }
}
