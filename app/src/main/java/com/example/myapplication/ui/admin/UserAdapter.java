package com.example.myapplication.ui.admin;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.model.User;
import com.example.myapplication.util.Formats;

import java.util.ArrayList;
import java.util.List;

public class UserAdapter extends RecyclerView.Adapter<UserAdapter.VH> {

    public interface Listener {
        void onMenu(View anchor, User user);
    }

    private final List<User> items = new ArrayList<>();
    private final Listener listener;

    public UserAdapter(Listener listener) {
        this.listener = listener;
    }

    public void submit(List<User> list) {
        items.clear();
        items.addAll(list);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new VH(LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_user, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull VH h, int position) {
        User u = items.get(position);
        h.avatar.setText(u.name.isEmpty() ? "?" : u.name.substring(0, 1).toUpperCase());
        h.name.setText(u.name);
        h.details.setText(u.email + (u.city != null && !u.city.isEmpty() ? " · " + u.city : "")
                + "\nJoined " + Formats.date(u.createdAt));
        badge(h.role, User.roleLabel(u.role),
                u.isDonor() ? R.color.status_completed : R.color.status_approved,
                u.isDonor() ? R.color.status_completed_bg : R.color.status_approved_bg);
        badge(h.active, u.active ? "Active" : "Deactivated",
                u.active ? R.color.status_neutral : R.color.status_rejected,
                u.active ? R.color.status_neutral_bg : R.color.status_rejected_bg);
        h.menu.setOnClickListener(v -> listener.onMenu(v, u));
        h.itemView.setOnClickListener(v -> listener.onMenu(h.menu, u));
    }

    private static void badge(TextView t, String label, int fg, int bg) {
        t.setText(label);
        t.setTextColor(ContextCompat.getColor(t.getContext(), fg));
        t.getBackground().mutate().setTint(ContextCompat.getColor(t.getContext(), bg));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView avatar, name, details, role, active;
        final View menu;

        VH(View v) {
            super(v);
            avatar = v.findViewById(R.id.tvAvatar);
            name = v.findViewById(R.id.tvName);
            details = v.findViewById(R.id.tvDetails);
            role = v.findViewById(R.id.tvRole);
            active = v.findViewById(R.id.tvActive);
            menu = v.findViewById(R.id.btnMenu);
        }
    }
}
