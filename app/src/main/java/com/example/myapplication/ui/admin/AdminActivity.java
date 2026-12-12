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
import com.example.myapplication.data.Db;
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
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.util.Async;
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
        if (!User.ROLE_ADMIN.equals(session.getRole())) {
            Navigator.logout(this);
            finish();
            return;
        }
        userDao = new UserDao();
        donationDao = new DonationDao();
        requestDao = new RequestDao();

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
            @Override public void afterTextChanged(Editable s) {
                search.removeCallbacks(searchRunnable);
                search.postDelayed(searchRunnable, 350);
            }
        });
        findViewById(R.id.btnReviewReports).setOnClickListener(v -> {
            TabLayout.Tab t = tabs.getTabAt(TAB_LISTINGS);
            if (t != null) {
                t.select();
                onTabChanged("REPORTED");
            }
        });
        ((TextView) findViewById(R.id.btnSyncNow)).setText("Test connection");
        findViewById(R.id.btnSyncNow).setOnClickListener(v -> testConnection());
        onTabChanged(null);

        // Make sure this admin account still exists and is active.
        Async.run(this, () -> userDao.getById(session.getUserId()), me -> {
            if (me == null || !me.isAdmin() || !me.active) {
                Navigator.logout(this);
                finish();
            }
        }, error -> { });
    }

    private final Runnable searchRunnable = this::load;
    private int loadSeq;

    /** Measures a round trip to the online database. */
    private void testConnection() {
        TextView status = findViewById(R.id.tvCloudStatus);
        status.setText("Checking…");
        Async.run(this, () -> {
            long start = System.currentTimeMillis();
            Db.query(c -> Db.count(c, "SELECT 1"));
            return System.currentTimeMillis() - start;
        }, ms -> status.setText("Connected · all phones share this data\nRound trip " + ms + " ms"),
                error -> status.setText("Not connected: " + error));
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
        if (!isOverview) {
            emptyView.setVisibility(View.GONE);
            Anim.skeleton(recycler, 5);
        } else {
            Anim.enter(overview, 0);
        }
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
        String f = filter;
        int seq = ++loadSeq; // drop results of older loads that finish late
        if (tab == TAB_OVERVIEW) {
            loadOverview(seq);
            return;
        }
        ImageView emptyIcon = findViewById(R.id.ivEmpty);
        TextView emptyTitle = findViewById(R.id.tvEmptyTitle);
        ((TextView) findViewById(R.id.tvEmptyBody)).setText("");

        if (tab == TAB_USERS) {
            Async.run(this, () -> {
                List<User> users = userDao.getAllUsers(q);
                if ("INACTIVE".equals(f)) users.removeIf(u -> u.active);
                else if (f != null) users.removeIf(u -> !f.equals(u.role));
                return users;
            }, users -> {
                if (seq != loadSeq) return;
                recycler.setAdapter(userAdapter);
                userAdapter.submit(users);
                emptyIcon.setImageResource(R.drawable.ic_person);
                emptyTitle.setText("No users found");
                UiUtils.showEmpty(emptyView, recycler, users.isEmpty());
            });
        } else if (tab == TAB_LISTINGS) {
            Async.run(this, () -> {
                List<Donation> list = donationDao.getAllForAdmin(q, "REPORTED".equals(f));
                if (Donation.STATUS_REMOVED.equals(f)) {
                    list.removeIf(d -> !Donation.STATUS_REMOVED.equals(d.status));
                }
                return list;
            }, list -> {
                if (seq != loadSeq) return;
                recycler.setAdapter(donationAdapter);
                donationAdapter.submit(list);
                emptyIcon.setImageResource(R.drawable.ic_flag);
                emptyTitle.setText("REPORTED".equals(f) ? "No reported listings" : "No listings found");
                UiUtils.showEmpty(emptyView, recycler, list.isEmpty());
            });
        } else {
            Async.run(this, () -> {
                List<DonationRequest> list = requestDao.getAll(f);
                if (!q.isEmpty()) {
                    list.removeIf(r -> !(contains(r.donationTitle, q) || contains(r.receiverName, q)
                            || contains(r.donorName, q)));
                }
                return list;
            }, list -> {
                if (seq != loadSeq) return;
                recycler.setAdapter(requestAdapter);
                requestAdapter.submit(list);
                emptyIcon.setImageResource(R.drawable.ic_inbox);
                emptyTitle.setText("No requests found");
                UiUtils.showEmpty(emptyView, recycler, list.isEmpty());
            });
        }
    }

    private static boolean contains(String s, String q) {
        return s != null && s.toLowerCase().contains(q);
    }

    private void loadOverview(int seq) {
        testConnection();
        Async.run(this, () -> {
            ImpactStats all = requestDao.getStats(-1, null);
            return new int[]{all.itemsDonated, all.successfulDonations,
                    userDao.countByRole(User.ROLE_DONOR), userDao.countByRole(User.ROLE_RECEIVER),
                    all.listings, all.pendingRequests, donationDao.countReported()};
        }, v -> {
            if (seq != loadSeq) return;
            stat(R.id.statItems, v[0], "Items donated");
            stat(R.id.statSuccess, v[1], "Successful donations");
            stat(R.id.statDonors, v[2], "Donors");
            stat(R.id.statReceivers, v[3], "Receivers");
            stat(R.id.statListings, v[4], "Listings");
            stat(R.id.statPending, v[5], "Pending requests");
            stat(R.id.statReported, v[6], "Reported");
        });
    }

    private void stat(int id, int value, String label) {
        View v = findViewById(id);
        Anim.countUp(v.findViewById(R.id.tvValue), value);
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
                .setPositiveButton(verb, (d, w) -> Async.run(this, () -> {
                    userDao.setActive(u.id, !u.active);
                    return true;
                }, ok -> {
                    Snackbar.make(root, u.name + (u.active ? " deactivated" : " activated"),
                            Snackbar.LENGTH_SHORT).show();
                    load();
                }))
                .show();
    }

    private void confirmDeleteUser(User u) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete " + u.name + "?")
                .setMessage("This permanently deletes the account with all of its listings, requests "
                        + "and notifications. This can't be undone.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> Async.run(this, () -> {
                    userDao.delete(u.id);
                    return true;
                }, ok -> {
                    Snackbar.make(root, "User deleted", Snackbar.LENGTH_SHORT).show();
                    load();
                }))
                .show();
    }

    private void confirmDeleteRequest(DonationRequest r) {
        new MaterialAlertDialogBuilder(this)
                .setTitle("Delete request?")
                .setMessage(r.receiverName + "'s request for \"" + r.donationTitle + "\" will be deleted."
                        + (DonationRequest.STATUS_APPROVED.equals(r.status)
                        ? " The reserved units go back to the listing." : ""))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (d, w) -> Async.run(this, () -> {
                    requestDao.deleteByAdmin(r.id);
                    return true;
                }, ok -> {
                    Snackbar.make(root, "Request deleted", Snackbar.LENGTH_SHORT).show();
                    load();
                }))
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
        Async.run(this, () -> new NotificationDao().unreadCount(session.getUserId()), unread -> {
            badge.setVisibility(unread > 0 ? View.VISIBLE : View.GONE);
            badge.setText(unread > 99 ? "99+" : String.valueOf(unread));
        }, error -> { });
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
