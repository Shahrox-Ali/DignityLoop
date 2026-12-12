package com.example.myapplication.ui.admin;

import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.data.CloudSync;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.data.NotificationDao;
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.ImpactStats;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.auth.Navigator;
import com.example.myapplication.ui.common.DonationAdapter;
import com.example.myapplication.ui.common.RequestAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.ui.donation.DonationDetailActivity;
import com.example.myapplication.ui.main.NotificationsActivity;
import com.example.myapplication.util.Formats;
import com.example.myapplication.util.ImageUtils;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;

import java.util.List;

/** Admin: platform stats and management of users, listings and requests. */
public class AdminActivity extends AppCompatActivity {

    private static final int TAB_OVERVIEW = 0, TAB_USERS = 1, TAB_LISTINGS = 2, TAB_REQUESTS = 3;

    private UserDao userDao;
    private DonationDao donationDao;
    private RequestDao requestDao;
    private SessionManager session;

    private TabLayout tabs;
    private View overview, listSection, filterScroll, emptyView, root;
    private EditText search;
    private ChipGroup chips;
    private RecyclerView recycler;
    private TextView badge;

    private UserAdapter userAdapter;
    private DonationAdapter donationAdapter;
    private RequestAdapter requestAdapter;

    /** Current chip filter: role for users, "REPORTED" for listings, status for requests. */
    private String filter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(this);
        userDao = new UserDao(this);
        User me = userDao.getById(session.getUserId());
        if (me == null || !me.isAdmin()) {
            Navigator.logout(this);
            finish();
            return;
        }
        donationDao = new DonationDao(this);
        requestDao = new RequestDao(this);

        setContentView(R.layout.activity_admin);
        root = findViewById(R.id.root);
        UiUtils.setupEdgeToEdge(this, root, findViewById(R.id.toolbar), true);
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar), "Admin dashboard", false);

        tabs = findViewById(R.id.tabs);
        overview = findViewById(R.id.overview);
        listSection = findViewById(R.id.listSection);
        filterScroll = findViewById(R.id.filterScroll);
        emptyView = findViewById(R.id.emptyView);
        search = findViewById(R.id.etSearch);
        chips = findViewById(R.id.chipGroup);
        recycler = findViewById(R.id.recycler);
        recycler.setLayoutManager(new LinearLayoutManager(this));

        userAdapter = new UserAdapter(this::showUserMenu);
        donationAdapter = new DonationAdapter(DonationAdapter.Mode.ADMIN, d ->
                startActivity(DonationDetailActivity.intent(this, d.id)));
        requestAdapter = new RequestAdapter(RequestAdapter.Mode.ADMIN, new RequestAdapter.Listener() {
            @Override
            public void onOpen(DonationRequest r) {
                startActivity(DonationDetailActivity.intent(AdminActivity.this, r.donationId));
            }

            @Override
            public void onDelete(DonationRequest r) {
                confirmDeleteRequest(r);
            }
        });

        for (String t : new String[]{"Overview", "Users", "Listings", "Requests"}) {
            tabs.addTab(tabs.newTab().setText(t));
        }
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) { onTabChanged(null); }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) { load(); }
        });
        findViewById(R.id.btnReviewReports).setOnClickListener(v -> {
            TabLayout.Tab t = tabs.getTabAt(TAB_LISTINGS);
            if (t != null) {
                t.select();
                onTabChanged("REPORTED");
            }
        });
        findViewById(R.id.btnSyncNow).setOnClickListener(v -> {
            v.setEnabled(false);
            ((TextView) findViewById(R.id.tvCloudStatus)).setText("Syncing…");
            CloudSync.syncNow(this, (ok, error) -> {
                v.setEnabled(true);
                showCloudStatus();
                Snackbar.make(root, ok ? "Synced to TiDB" : "Sync failed: " + error,
                        Snackbar.LENGTH_LONG).show();
            });
        });
        onTabChanged(null);
    }

    private void showCloudStatus() {
        TextView status = findViewById(R.id.tvCloudStatus);
        if (!CloudSync.isConfigured()) {
            status.setText("Not configured. Add tidb.properties and rebuild.");
            return;
        }
        long last = CloudSync.lastSyncTime(this);
        String error = CloudSync.lastError(this);
        String text = last > 0 ? "Last synced " + Formats.relative(last) : "Not synced yet";
        if (error != null) text += "\nLast error: " + error;
        status.setText(text);
    }

    /** Rebuilds the filter chips for the selected tab. */
    private void onTabChanged(String initialFilter) {
        int tab = tabs.getSelectedTabPosition();
        boolean isOverview = tab == TAB_OVERVIEW;
        overview.setVisibility(isOverview ? View.VISIBLE : View.GONE);
        listSection.setVisibility(isOverview ? View.GONE : View.VISIBLE);
        chips.removeAllViews();
        filter = initialFilter;
        search.setText("");

        String[][] options;
        if (tab == TAB_USERS) {
            options = new String[][]{{"All", null}, {"Donors", User.ROLE_DONOR},
                    {"Receivers", User.ROLE_RECEIVER}, {"Deactivated", "INACTIVE"}};
            search.setHint("Search name or email");
        } else if (tab == TAB_LISTINGS) {
            options = new String[][]{{"All", null}, {"Reported", "REPORTED"},
                    {"Removed", Donation.STATUS_REMOVED}};
            search.setHint("Search items");
        } else if (tab == TAB_REQUESTS) {
            options = new String[][]{{"All", null}, {"Pending", DonationRequest.STATUS_PENDING},
                    {"Approved", DonationRequest.STATUS_APPROVED},
                    {"Completed", DonationRequest.STATUS_COMPLETED},
                    {"Rejected", DonationRequest.STATUS_REJECTED},
                    {"Cancelled", DonationRequest.STATUS_CANCELLED}};
            search.setHint("Search item or person");
        } else {
            options = new String[0][];
        }
        for (String[] o : options) {
            String value = o[1];
            boolean checked = (value == null && filter == null) || (value != null && value.equals(filter));
            Chip chip = UiUtils.addFilterChip(chips, o[0], checked);
            chip.setOnCheckedChangeListener((b, isChecked) -> {
                if (isChecked) {
                    filter = value;
                    load();
                }
            });
        }
        filterScroll.setVisibility(options.length > 0 ? View.VISIBLE : View.GONE);
        load();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (tabs != null) load();
        refreshBadge();
    }

    private void load() {
        int tab = tabs.getSelectedTabPosition();
        String q = search.getText() == null ? "" : search.getText().toString().trim().toLowerCase();
        ImageView emptyIcon = findViewById(R.id.ivEmpty);
        TextView emptyTitle = findViewById(R.id.tvEmptyTitle);
        ((TextView) findViewById(R.id.tvEmptyBody)).setText("");

        if (tab == TAB_OVERVIEW) {
            loadOverview();
            return;
        }
        boolean empty;
        if (tab == TAB_USERS) {
            List<User> users = userDao.getAllUsers(q);
            if ("INACTIVE".equals(filter)) {
                users.removeIf(u -> u.active);
            } else if (filter != null) {
                users.removeIf(u -> !filter.equals(u.role));
            }
            recycler.setAdapter(userAdapter);
            userAdapter.submit(users);
            empty = users.isEmpty();
            emptyIcon.setImageResource(R.drawable.ic_person);
            emptyTitle.setText("No users found");
        } else if (tab == TAB_LISTINGS) {
            List<Donation> list = donationDao.getAllForAdmin(q, "REPORTED".equals(filter));
            if (Donation.STATUS_REMOVED.equals(filter)) {
                list.removeIf(d -> !Donation.STATUS_REMOVED.equals(d.status));
            }
            recycler.setAdapter(donationAdapter);
            donationAdapter.submit(list);
            empty = list.isEmpty();
            emptyIcon.setImageResource(R.drawable.ic_flag);
            emptyTitle.setText("REPORTED".equals(filter) ? "No reported listings" : "No listings found");
        } else {
            List<DonationRequest> list = requestDao.getAll(filter);
            if (!q.isEmpty()) {
                list.removeIf(r -> !(contains(r.donationTitle, q) || contains(r.receiverName, q)
                        || contains(r.donorName, q)));
            }
            recycler.setAdapter(requestAdapter);
            requestAdapter.submit(list);
            empty = list.isEmpty();
            emptyIcon.setImageResource(R.drawable.ic_inbox);
            emptyTitle.setText("No requests found");
        }
        UiUtils.showEmpty(emptyView, recycler, empty);
    }

    private static boolean contains(String s, String q) {
        return s != null && s.toLowerCase().contains(q);
    }

    private void loadOverview() {
        showCloudStatus();
        ImpactStats all = requestDao.getStats(-1, null);
        stat(R.id.statItems, all.itemsDonated, "Items donated");
        stat(R.id.statSuccess, all.successfulDonations, "Successful donations");
        stat(R.id.statDonors, userDao.countByRole(User.ROLE_DONOR), "Donors");
        stat(R.id.statReceivers, userDao.countByRole(User.ROLE_RECEIVER), "Receivers");
        stat(R.id.statListings, all.listings, "Listings");
        stat(R.id.statPending, all.pendingRequests, "Pending requests");
        int reported = donationDao.getAllForAdmin(null, true).size();
        stat(R.id.statReported, reported, "Reported");
    }

    private void stat(int id, int value, String label) {
        View v = findViewById(id);
        ((TextView) v.findViewById(R.id.tvValue)).setText(String.valueOf(value));
        ((TextView) v.findViewById(R.id.tvLabel)).setText(label);
    }

    private void showUserMenu(View anchor, User u) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.inflate(R.menu.menu_user_actions);
        menu.getMenu().findItem(R.id.action_toggle_active).setTitle(u.active ? "Deactivate" : "Activate");
        menu.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_toggle_active) {
                toggleActive(u);
            } else if (item.getItemId() == R.id.action_delete_user) {
                confirmDeleteUser(u);
            }
            return true;
        });
        menu.show();
    }

    private void toggleActive(User u) {
        String verb = u.active ? "Deactivate" : "Activate";
        new MaterialAlertDialogBuilder(this)
                .setTitle(verb + " " + u.name + "?")
                .setMessage(u.active
                        ? "They won't be able to log in, and their listings will be hidden from receivers."
                        : "They will be able to log in again.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(verb, (d, w) -> {
                    userDao.setActive(u.id, !u.active);
                    Snackbar.make(root, u.name + (u.active ? " deactivated" : " activated"),
                            Snackbar.LENGTH_SHORT).show();
                    load();
                })
                .show();
    }

    private void confirmDeleteUser(User u) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete " + u.name + "?")
                .setMessage("This permanently deletes the account with all of its listings, requests "
                        + "and notifications. This can't be undone.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    for (Donation donation : donationDao.getByDonor(u.id)) {
                        ImageUtils.deleteImage(donation.imagePath);
                    }
                    userDao.delete(u.id);
                    Snackbar.make(root, "User deleted", Snackbar.LENGTH_SHORT).show();
                    load();
                })
                .show();
    }

    private void confirmDeleteRequest(DonationRequest r) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete request?")
                .setMessage(r.receiverName + "'s request for \"" + r.donationTitle + "\" will be deleted."
                        + (DonationRequest.STATUS_APPROVED.equals(r.status)
                        ? " The reserved units go back to the listing." : ""))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> {
                    requestDao.deleteByAdmin(r.id);
                    Snackbar.make(root, "Request deleted", Snackbar.LENGTH_SHORT).show();
                    load();
                })
                .show();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_admin, menu);
        MenuItem item = menu.findItem(R.id.action_notifications);
        View action = item.getActionView();
        if (action != null) {
            badge = action.findViewById(R.id.tvBadge);
            action.setOnClickListener(v -> onOptionsItemSelected(item));
        }
        refreshBadge();
        return true;
    }

    private void refreshBadge() {
        if (badge == null) return;
        int unread = new NotificationDao(this).unreadCount(session.getUserId());
        badge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
        badge.setText(unread > 99 ? "99+" : String.valueOf(unread));
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_notifications) {
            startActivity(new Intent(this, NotificationsActivity.class));
            return true;
        }
        if (item.getItemId() == R.id.action_logout) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Log out?")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton(R.string.logout, (d, w) -> {
                        Navigator.logout(this);
                        finish();
                    })
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
