package com.example.myapplication.ui.common;

import android.graphics.Typeface;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.model.AppNotification;
import com.example.myapplication.util.Formats;

import java.util.ArrayList;
import java.util.List;

public class NotificationAdapter extends RecyclerView.Adapter<NotificationAdapter.VH> {

    private final List<AppNotification> items = new ArrayList<>();

    public void submit(List<AppNotification> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_notification, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        AppNotification n = items.get(position);
        h.title.setText(n.title);
        h.title.setTypeface(null, n.read ? Typeface.NORMAL : Typeface.BOLD);
        h.message.setText(n.message);
        h.time.setText(Formats.relative(n.createdAt));
        h.dot.setVisibility(n.read ? View.INVISIBLE : View.VISIBLE);
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView title, message, time;
        final View dot;

        VH(View v) {
            super(v);
            title = v.findViewById(R.id.tvTitle);
            message = v.findViewById(R.id.tvMessage);
            time = v.findViewById(R.id.tvTime);
            dot = v.findViewById(R.id.dotUnread);
        }
    }
}
