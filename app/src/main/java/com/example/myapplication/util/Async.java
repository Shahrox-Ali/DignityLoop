package com.example.myapplication.util;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;

import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentActivity;
import androidx.lifecycle.Lifecycle;

import com.example.myapplication.R;
import com.example.myapplication.data.Db;
import com.google.android.material.snackbar.Snackbar;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs database work on a background thread and delivers the result on the main thread,
 * only if the screen is still alive. Shows the screen's loading bar (view id "progress")
 * while work is running, and a "Retry" snackbar on failure.
 */
public final class Async {

    private static final String TAG = "Async";
    private static final ExecutorService IO = Executors.newFixedThreadPool(4);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    public interface Task<T> {
        T call() throws Exception;
    }

    public interface Ok<T> {
        void accept(T value);
    }

    public interface Err {
        void accept(String message);
    }

    private Async() {}

    /** Background work with no UI (fire and forget). */
    public static void background(Task<?> task) {
        IO.execute(() -> {
            try {
                task.call();
            } catch (Exception e) {
                Log.w(TAG, "Background task failed", e);
            }
        });
    }

    public static <T> void run(FragmentActivity activity, Task<T> task, Ok<T> ok) {
        run(activity, null, task, ok, null);
    }

    public static <T> void run(FragmentActivity activity, Task<T> task, Ok<T> ok, @Nullable Err err) {
        run(activity, null, task, ok, err);
    }

    public static <T> void run(Fragment fragment, Task<T> task, Ok<T> ok) {
        run(fragment.requireActivity(), fragment, task, ok, null);
    }

    public static <T> void run(Fragment fragment, Task<T> task, Ok<T> ok, @Nullable Err err) {
        run(fragment.requireActivity(), fragment, task, ok, err);
    }

    private static <T> void run(FragmentActivity activity, @Nullable Fragment fragment, Task<T> task,
                                Ok<T> ok, @Nullable Err err) {
        showProgress(activity, +1);
        IO.execute(() -> {
            T result = null;
            Throwable error = null;
            try {
                result = task.call();
            } catch (Throwable t) {
                Log.w(TAG, "Task failed", t);
                error = t;
            }
            final T r = result;
            final Throwable e = error;
            MAIN.post(() -> {
                showProgress(activity, -1);
                if (!alive(activity, fragment)) return;
                if (e == null) {
                    ok.accept(r);
                } else if (err != null) {
                    err.accept(Db.friendlyError(e));
                } else {
                    View anchor = fragment != null && fragment.getView() != null
                            ? fragment.getView() : activity.findViewById(android.R.id.content);
                    Snackbar.make(anchor, Db.friendlyError(e), Snackbar.LENGTH_INDEFINITE)
                            .setAction("Retry", v -> run(activity, fragment, task, ok, null))
                            .show();
                }
            });
        });
    }

    private static boolean alive(Activity activity, @Nullable Fragment fragment) {
        if (activity.isFinishing() || activity.isDestroyed()) return false;
        if (fragment != null) {
            return fragment.isAdded() && fragment.getView() != null
                    && fragment.getViewLifecycleOwner().getLifecycle().getCurrentState()
                    .isAtLeast(Lifecycle.State.CREATED);
        }
        return true;
    }

    private static void showProgress(Activity activity, int delta) {
        View bar = activity.findViewById(R.id.progress);
        if (bar == null) return;
        Object tag = bar.getTag(R.id.progress);
        int count = Math.max(0, (tag instanceof Integer ? (Integer) tag : 0) + delta);
        bar.setTag(R.id.progress, count);
        bar.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
    }
}
