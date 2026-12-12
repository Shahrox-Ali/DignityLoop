package com.example.myapplication.ui.main;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.NotificationDao;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.auth.Navigator;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.ui.donation.AddEditDonationActivity;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.NotificationHelper;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.bottomnavigation.BottomNavigationView;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

/** Home shell for donors and receivers: bottom navigation between four tabs. */
public class MainActivity extends AppCompatActivity {

    private static final String STATE_TAB = "tab";

    private SessionManager session;
    private BottomNavigationView bottomNav;
    private ExtendedFloatingActionButton fab;
    private TextView notificationBadge;
    private boolean isDonor;
    private int lastUnread;

    private final ActivityResultLauncher<String> notificationPermission =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) NotificationHelper.showUnreadSummary(this, lastUnread);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(this);
        if (!session.isLoggedIn() || User.ROLE_ADMIN.equals(session.getRole())) {
            if (session.isLoggedIn()) Navigator.openHome(this, session.getRole());
            else Navigator.logout(this);
            finish();
            return;
        }
        isDonor = User.ROLE_DONOR.equals(session.getRole());

        setContentView(R.layout.activity_main);
        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), findViewById(R.id.toolbar), false);
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar), getString(R.string.app_name), false);

        fab = findViewById(R.id.fabDonate);
        fab.setOnClickListener(v -> startActivity(new Intent(this, AddEditDonationActivity.class)));

        bottomNav = findViewById(R.id.bottomNav);
        bottomNav.getMenu().findItem(R.id.nav_mine)
                .setTitle(isDonor ? R.string.nav_my_donations : R.string.nav_my_requests);
        bottomNav.setOnItemSelectedListener(item -> {
            showTab(item.getItemId());
            return true;
        });
        int tab = savedInstanceState != null
                ? savedInstanceState.getInt(STATE_TAB, R.id.nav_home) : R.id.nav_home;
        bottomNav.setSelectedItemId(tab);

        // The account may have been deactivated or deleted by an admin since the last visit.
        Async.run(this, () -> new UserDao().getById(session.getUserId()), user -> {
            if (user == null || !user.active) {
                Navigator.logout(this);
                finish();
            }
        }, error -> { /* offline: the screens show their own retry */ });

        if (savedInstanceState == null) askNotificationPermission();
    }

    private void showTab(int id) {
        Fragment f;
        String title;
        if (id == R.id.nav_browse) {
            f = new BrowseFragment();
            title = getString(R.string.nav_browse);
        } else if (id == R.id.nav_mine) {
            f = isDonor ? new MyDonationsFragment() : new MyRequestsFragment();
            title = getString(isDonor ? R.string.nav_my_donations : R.string.nav_my_requests);
        } else if (id == R.id.nav_profile) {
            f = new ProfileFragment();
            title = getString(R.string.nav_profile);
        } else {
            f = new HomeFragment();
            title = getString(R.string.app_name);
        }
        if (getSupportActionBar() != null) getSupportActionBar().setTitle(title);
        fab.setVisibility(isDonor && (id == R.id.nav_home || id == R.id.nav_mine)
                ? View.VISIBLE : View.GONE);
        getSupportFragmentManager().beginTransaction()
                .setReorderingAllowed(true)
                .setCustomAnimations(R.anim.tab_fade_in, R.anim.tab_fade_out)
                .replace(R.id.container, f)
                .commit();
    }

    /** Used by fragments, e.g. "See all" on the home tab. */
    public void selectTab(int id) {
        bottomNav.setSelectedItemId(id);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (bottomNav != null) outState.putInt(STATE_TAB, bottomNav.getSelectedItemId());
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_main, menu);
        MenuItem item = menu.findItem(R.id.action_notifications);
        View action = item.getActionView();
        if (action != null) {
            notificationBadge = action.findViewById(R.id.tvBadge);
            action.setOnClickListener(v -> onOptionsItemSelected(item));
        }
        refreshBadge();
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_notifications) {
            startActivity(new Intent(this, NotificationsActivity.class));
            return true;
        }
        return super.onOptionsItemSelected(item);
    }

    @Override
    protected void onResume() {
        super.onResume();
        refreshBadge();
    }

    public void refreshBadge() {
        Async.run(this, () -> new NotificationDao().unreadCount(session.getUserId()), unread -> {
            lastUnread = unread;
            if (notificationBadge == null) return;
            notificationBadge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
            notificationBadge.setText(unread > 99 ? "99+" : String.valueOf(unread));
        }, error -> { /* badge is optional */ });
    }

    private void askNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS);
        } else {
            Async.run(this, () -> new NotificationDao().unreadCount(session.getUserId()),
                    unread -> NotificationHelper.showUnreadSummary(this, unread), error -> { });
        }
    }
}
