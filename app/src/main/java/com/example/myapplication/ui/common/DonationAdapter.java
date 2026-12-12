package com.example.myapplication.ui.common;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.model.Donation;
import com.example.myapplication.util.Formats;
import com.example.myapplication.util.ImageUtils;

import java.util.ArrayList;
import java.util.List;

public class DonationAdapter extends RecyclerView.Adapter<DonationAdapter.VH> {

    public enum Mode { BROWSE, OWNER, ADMIN }

    public interface Listener {
        void onOpen(Donation d);

        default void onEdit(Donation d) {}

        default void onDelete(Donation d) {}
    }

    private final List<Donation> items = new ArrayList<>();
    private final Mode mode;
    private final Listener listener;

    public DonationAdapter(Mode mode, Listener listener) {
        this.mode = mode;
        this.listener = listener;
    }

    public void submit(List<Donation> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_donation, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        Donation d = items.get(position);
        h.title.setText(d.title);
        h.meta.setText(d.category + " · " + d.condition);
        String where = d.location != null && !d.location.isEmpty() ? " · " + d.location : "";
        if (mode == Mode.OWNER) {
            h.sub.setText("Posted " + Formats.relative(d.createdAt) + where);
        } else {
            h.sub.setText("by " + d.donorName + where);
        }
        UiUtils.styleDonationStatus(h.status, d);
        ImageUtils.loadDonationPhoto(h.image, d.id, d.hasImage, d.updatedAt, true);

        boolean owner = mode == Mode.OWNER;
        boolean editable = owner && !Donation.STATUS_REMOVED.equals(d.status);
        h.edit.setVisibility(editable ? View.VISIBLE : View.GONE);
        h.delete.setVisibility(owner ? View.VISIBLE : View.GONE);

        if (mode == Mode.ADMIN && d.reportCount > 0) {
            h.reports.setVisibility(View.VISIBLE);
            h.reports.setText(d.reportCount + (d.reportCount == 1 ? " report" : " reports"));
            h.reports.setTextColor(ContextCompat.getColor(h.itemView.getContext(), R.color.status_rejected));
            h.reports.getBackground().mutate().setTint(
                    ContextCompat.getColor(h.itemView.getContext(), R.color.status_rejected_bg));
        } else {
            h.reports.setVisibility(View.GONE);
        }

        h.itemView.setOnClickListener(v -> listener.onOpen(d));
        h.edit.setOnClickListener(v -> listener.onEdit(d));
        h.delete.setOnClickListener(v -> listener.onDelete(d));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final ImageView image;
        final TextView title, meta, sub, status, reports;
        final ImageButton edit, delete;

        VH(View v) {
            super(v);
            image = v.findViewById(R.id.ivImage);
            title = v.findViewById(R.id.tvTitle);
            meta = v.findViewById(R.id.tvMeta);
            sub = v.findViewById(R.id.tvSub);
            status = v.findViewById(R.id.tvStatus);
            reports = v.findViewById(R.id.tvReports);
            edit = v.findViewById(R.id.btnEdit);
            delete = v.findViewById(R.id.btnDelete);
        }
    }
}
