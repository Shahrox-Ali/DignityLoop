package com.example.myapplication.ui.main;

import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.app.NotificationManagerCompat;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.NotificationDao;
import com.example.myapplication.model.AppNotification;
import com.example.myapplication.ui.common.NotificationAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.List;

public class NotificationsActivity extends AppCompatActivity {

    private NotificationDao dao;
    private NotificationAdapter adapter;
    private RecyclerView recycler;
    private long userId;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SessionManager session = new SessionManager(this);
        if (!session.isLoggedIn()) {
            finish();
            return;
        }
        setContentView(R.layout.activity_list);
        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), findViewById(R.id.toolbar), true);
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar), "Notifications", true);
        userId = session.getUserId();
        dao = new NotificationDao();

        ((ImageView) findViewById(R.id.ivEmpty)).setImageResource(R.drawable.ic_notifications);
        ((TextView) findViewById(R.id.tvEmptyTitle)).setText("You're all caught up");
        ((TextView) findViewById(R.id.tvEmptyBody))
                .setText("Updates about your donations and requests will appear here.");

        recycler = findViewById(R.id.recycler);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        recycler.addItemDecoration(new DividerItemDecoration(this, DividerItemDecoration.VERTICAL));
        adapter = new NotificationAdapter();
        recycler.setAdapter(adapter);
        Anim.skeleton(recycler, 5);
        NotificationManagerCompat.from(this).cancelAll();
        load(true);
    }

    private void load(boolean markRead) {
        Async.run(this, () -> {
            List<AppNotification> list = dao.getForUser(userId);
            // Seen now: mark read so the badge clears, while this list still shows them as new.
            if (markRead) dao.markAllRead(userId);
            return list;
        }, list -> {
            adapter.submit(list);
            UiUtils.showEmpty(findViewById(R.id.emptyView), recycler, list.isEmpty());
        });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.menu_notifications, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        if (item.getItemId() == R.id.action_clear) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle("Clear all notifications?")
                    .setNegativeButton(R.string.cancel, null)
                    .setPositiveButton("Clear", (d, w) -> Async.run(this, () -> {
                        dao.clearAll(userId);
                        return true;
                    }, done -> load(false)))
                    .show();
            return true;
        }
        return super.onOptionsItemSelected(item);
    }
}
