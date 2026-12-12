package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;

public class SplashActivity extends AppCompatActivity {

    private static final long SPLASH_MS = 1200;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable next = this::route;
    private SessionManager session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_splash);
        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), null, true, true);
        session = new SessionManager(this);

        View logo = findViewById(R.id.logoFrame);
        logo.setScaleX(0.6f);
        logo.setScaleY(0.6f);
        logo.setAlpha(0f);
        logo.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(600)
                .setInterpolator(new android.view.animation.OvershootInterpolator(1.6f))
                .withEndAction(() -> Anim.float_(logo)).start();
        findViewById(R.id.appName).setAlpha(0f);
        findViewById(R.id.appName).animate().alpha(1f).setStartDelay(300).setDuration(500).start();
        findViewById(R.id.tagline).setAlpha(0f);
        findViewById(R.id.tagline).animate().alpha(1f).setStartDelay(500).setDuration(500).start();
        findViewById(R.id.btnRetry).setOnClickListener(v -> route());

        handler.postDelayed(next, SPLASH_MS);
    }

    private void route() {
        if (!session.isLoggedIn()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }
        showError(null);
        // Re-check the account online: it may have been deactivated or deleted by an admin.
        Async.run(this, () -> new UserDao().getById(session.getUserId()), user -> {
            if (user != null && user.active) {
                session.login(user.id, user.role, user.name, user.email);
                Navigator.openHome(this, user.role);
            } else {
                session.logout();
                startActivity(new Intent(this, LoginActivity.class));
            }
            finish();
        }, this::showError);
    }

    private void showError(String error) {
        boolean has = error != null;
        TextView tv = findViewById(R.id.tvSplashError);
        tv.setText(error);
        tv.setVisibility(has ? View.VISIBLE : View.GONE);
        findViewById(R.id.btnRetry).setVisibility(has ? View.VISIBLE : View.GONE);
        findViewById(R.id.splashProgress).setVisibility(has ? View.GONE : View.VISIBLE);
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacks(next);
        super.onDestroy();
    }
}
