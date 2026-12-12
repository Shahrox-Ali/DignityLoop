package com.example.myapplication.ui.common;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.progressindicator.CircularProgressIndicatorSpec;
import com.google.android.material.progressindicator.IndeterminateDrawable;

/** Small animation helpers used across the app. */
public final class Anim {

    private Anim() {}

    /** Counts a number up from 0 (or its current value) to the target. */
    public static void countUp(TextView view, int target) {
        Object tag = view.getTag(R.id.image_key);
        int from = tag instanceof Integer ? (Integer) tag : 0;
        view.setTag(R.id.image_key, target);
        if (from == target) {
            view.setText(String.valueOf(target));
            return;
        }
        ValueAnimator a = ValueAnimator.ofInt(from, target);
        a.setDuration(Math.min(1200, 500 + Math.abs(target - from) * 20L));
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(v -> view.setText(String.valueOf(v.getAnimatedValue())));
        a.start();
        if (from == 0) pop(view);
    }

    /** A quick bounce, e.g. when a value appears. */
    public static void pop(View v) {
        v.setScaleX(0.6f);
        v.setScaleY(0.6f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(420)
                .setInterpolator(new OvershootInterpolator(2.5f)).start();
    }

    /** Fades and lifts a view into place. */
    public static void enter(View v, long delay) {
        v.setAlpha(0f);
        v.setTranslationY(v.getResources().getDisplayMetrics().density * 24);
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(420)
                .setInterpolator(new DecelerateInterpolator(1.6f)).start();
    }

    /** Fades a view in when it becomes visible. */
    public static void fadeIn(View v) {
        if (v.getVisibility() == View.VISIBLE && v.getAlpha() == 1f && v.getTag(R.id.progress) != null) return;
        v.setTag(R.id.progress, Boolean.TRUE);
        v.setAlpha(0f);
        v.setVisibility(View.VISIBLE);
        v.animate().alpha(1f).setDuration(250).start();
    }

    /** Gentle endless floating motion, for empty-state icons and the splash logo. */
    public static void float_(View v) {
        float d = v.getResources().getDisplayMetrics().density * 6;
        ValueAnimator a = ValueAnimator.ofFloat(-d, d);
        a.setDuration(1600);
        a.setRepeatMode(ValueAnimator.REVERSE);
        a.setRepeatCount(ValueAnimator.INFINITE);
        a.addUpdateListener(x -> v.setTranslationY((float) x.getAnimatedValue()));
        v.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(@NonNull View view) { }
            @Override public void onViewDetachedFromWindow(@NonNull View view) { a.cancel(); }
        });
        a.start();
    }

    /** Puts a spinner inside a button while it works, and restores it afterwards. */
    public static void buttonLoading(View view, boolean loading) {
        view.setEnabled(!loading);
        if (!(view instanceof MaterialButton)) return;
        MaterialButton b = (MaterialButton) view;
        if (loading) {
            if (b.getTag(R.id.progress) == null) b.setTag(R.id.progress, b.getText());
            CircularProgressIndicatorSpec spec = new CircularProgressIndicatorSpec(b.getContext(), null, 0,
                    com.google.android.material.R.style.Widget_Material3_CircularProgressIndicator_ExtraSmall);
            ColorStateList tint = b.getTextColors();
            spec.indicatorColors = new int[]{tint.getDefaultColor()};
            b.setIcon(IndeterminateDrawable.createCircularDrawable(b.getContext(), spec));
            b.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
            b.setText("Please wait…");
        } else {
            Object text = b.getTag(R.id.progress);
            if (text instanceof CharSequence) b.setText((CharSequence) text);
            b.setTag(R.id.progress, null);
            b.setIcon(null);
        }
    }

    /** Shows shimmering placeholder rows until the real list arrives (see UiUtils.showEmpty). */
    public static void skeleton(RecyclerView rv, int rows) {
        RecyclerView.Adapter<?> real = rv.getAdapter();
        if (real instanceof SkeletonAdapter) return;
        rv.setTag(R.id.progress, real);
        rv.setAdapter(new SkeletonAdapter(rows));
        rv.setVisibility(View.VISIBLE);
    }

    /** Swaps a skeleton back to the real adapter and plays the list entrance. */
    public static void reveal(RecyclerView rv) {
        if (rv.getAdapter() instanceof SkeletonAdapter) {
            Object real = rv.getTag(R.id.progress);
            if (real instanceof RecyclerView.Adapter) rv.setAdapter((RecyclerView.Adapter<?>) real);
        }
        rv.scheduleLayoutAnimation();
    }

    static final class SkeletonAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final int rows;

        SkeletonAdapter(int rows) {
            this.rows = rows;
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_skeleton, parent, false);
            return new RecyclerView.ViewHolder(v) { };
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            holder.itemView.setAlpha(1f - position * 0.12f);
        }

        @Override
        public int getItemCount() {
            return rows;
        }
    }
}
