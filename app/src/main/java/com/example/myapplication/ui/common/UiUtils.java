package com.example.myapplication.ui.common;

import android.graphics.Color;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

import androidx.activity.ComponentActivity;
import androidx.activity.EdgeToEdge;
import androidx.activity.SystemBarStyle;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import com.example.myapplication.R;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputLayout;

public final class UiUtils {
    private UiUtils() {}

    /**
     * Draws behind the system bars (required from Android 15) and pads the views so content
     * isn't hidden: the toolbar gets the status-bar height, the root gets nav-bar/keyboard height.
     */
    public static void setupEdgeToEdge(ComponentActivity activity, View root,
                                       @Nullable View topBar, boolean padBottom) {
        // Screens with the green toolbar need light status-bar icons; plain light screens need dark ones.
        setupEdgeToEdge(activity, root, topBar, padBottom, topBar != null);
    }

    public static void setupEdgeToEdge(ComponentActivity activity, View root, @Nullable View topBar,
                                       boolean padBottom, boolean darkTop) {
        EdgeToEdge.enable(activity,
                darkTop ? SystemBarStyle.dark(Color.TRANSPARENT)
                        : SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x80, 0x1b, 0x1b, 0x1b)),
                SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x80, 0x1b, 0x1b, 0x1b)));
        final int topBarPadTop = topBar != null ? topBar.getPaddingTop() : 0;
        final int rootPadTop = root.getPaddingTop();
        final int rootPadBottom = root.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(root, (v, insets) -> {
            Insets bars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            if (topBar != null) {
                topBar.setPadding(topBar.getPaddingLeft(), topBarPadTop + bars.top,
                        topBar.getPaddingRight(), topBar.getPaddingBottom());
            }
            int top = topBar == null ? rootPadTop + bars.top : rootPadTop;
            int bottom = padBottom ? rootPadBottom + Math.max(bars.bottom, ime.bottom) : rootPadBottom;
            v.setPadding(bars.left, top, bars.right, bottom);
            return padBottom ? WindowInsetsCompat.CONSUMED : insets;
        });
    }

    /** Sets the toolbar as action bar with an optional back arrow. */
    public static void setupToolbar(AppCompatActivity activity, Toolbar toolbar, String title,
                                    boolean showBack) {
        activity.setSupportActionBar(toolbar);
        if (activity.getSupportActionBar() != null) {
            activity.getSupportActionBar().setTitle(title);
            activity.getSupportActionBar().setDisplayHomeAsUpEnabled(showBack);
        }
        if (showBack) {
            toolbar.setNavigationOnClickListener(v -> activity.getOnBackPressedDispatcher().onBackPressed());
        }
    }

    public static String text(TextInputLayout layout) {
        return layout.getEditText() == null || layout.getEditText().getText() == null
                ? "" : layout.getEditText().getText().toString();
    }

    public static void setText(TextInputLayout layout, String value) {
        if (layout.getEditText() != null) layout.getEditText().setText(value);
    }

    /** Shows the error (or clears it) and returns true when valid. */
    public static boolean check(TextInputLayout layout, @Nullable String error) {
        layout.setError(error);
        layout.setErrorEnabled(error != null);
        return error == null;
    }

    public static void styleRequestStatus(TextView badge, String status) {
        int fg, bg;
        switch (status) {
            case DonationRequest.STATUS_PENDING:
                fg = R.color.status_pending; bg = R.color.status_pending_bg; break;
            case DonationRequest.STATUS_APPROVED:
                fg = R.color.status_approved; bg = R.color.status_approved_bg; break;
            case DonationRequest.STATUS_COMPLETED:
                fg = R.color.status_completed; bg = R.color.status_completed_bg; break;
            case DonationRequest.STATUS_REJECTED:
                fg = R.color.status_rejected; bg = R.color.status_rejected_bg; break;
            default:
                fg = R.color.status_neutral; bg = R.color.status_neutral_bg;
        }
        paint(badge, DonationRequest.statusLabel(status), fg, bg);
    }

    public static void styleDonationStatus(TextView badge, Donation d) {
        if (Donation.STATUS_REMOVED.equals(d.status)) {
            paint(badge, Donation.statusLabel(d.status), R.color.status_rejected, R.color.status_rejected_bg);
        } else if (d.isAvailable()) {
            paint(badge, d.availableQuantity + " of " + d.quantity + " available",
                    R.color.status_completed, R.color.status_completed_bg);
        } else {
            paint(badge, Donation.statusLabel(Donation.STATUS_CLAIMED),
                    R.color.status_neutral, R.color.status_neutral_bg);
        }
    }

    private static void paint(TextView badge, String label, int fg, int bg) {
        badge.setText(label);
        badge.setTextColor(ContextCompat.getColor(badge.getContext(), fg));
        badge.getBackground().mutate().setTint(ContextCompat.getColor(badge.getContext(), bg));
    }

    /** Adds a single-select filter chip to the group. */
    public static Chip addFilterChip(ChipGroup group, String label, boolean checked) {
        Chip chip = (Chip) LayoutInflater.from(group.getContext())
                .inflate(R.layout.item_chip_filter, group, false);
        chip.setText(label);
        chip.setId(View.generateViewId());
        group.addView(chip);
        chip.setChecked(checked);
        return chip;
    }

    public static void showEmpty(View emptyView, View list, boolean empty) {
        if (list instanceof androidx.recyclerview.widget.RecyclerView) {
            Anim.reveal((androidx.recyclerview.widget.RecyclerView) list);
        }
        boolean wasVisible = emptyView.getVisibility() == View.VISIBLE;
        emptyView.setVisibility(empty ? View.VISIBLE : View.GONE);
        list.setVisibility(empty ? View.GONE : View.VISIBLE);
        if (empty && !wasVisible) {
            Anim.enter(emptyView, 0);
            View icon = emptyView.findViewById(com.example.myapplication.R.id.ivEmpty);
            if (icon != null && icon.getTag(com.example.myapplication.R.id.image_key) == null) {
                icon.setTag(com.example.myapplication.R.id.image_key, Boolean.TRUE);
                Anim.float_(icon);
            }
        }
    }
}
