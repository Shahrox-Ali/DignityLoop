package com.example.myapplication.ui.main;

import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.ImpactStats;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.common.RequestAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.ui.donation.DonationDetailActivity;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;

import java.util.List;

/** Completed donations the user gave or received. */
public class HistoryActivity extends AppCompatActivity {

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
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar), "Donation history", true);

        long me = session.getUserId();
        boolean donor = User.ROLE_DONOR.equals(session.getRole());
        RequestDao dao = new RequestDao();
        String role = session.getRole();

        ((ImageView) findViewById(R.id.ivEmpty)).setImageResource(R.drawable.ic_history);
        ((TextView) findViewById(R.id.tvEmptyTitle)).setText("No completed donations yet");
        ((TextView) findViewById(R.id.tvEmptyBody)).setText(donor
                ? "Once you hand over an approved item and mark it done, it shows up here."
                : "Items you receive will show up here once the donor marks them handed over.");

        RecyclerView recycler = findViewById(R.id.recycler);
        recycler.setLayoutManager(new LinearLayoutManager(this));
        RequestAdapter adapter = new RequestAdapter(RequestAdapter.Mode.HISTORY,
                new RequestAdapter.Listener() {
                    @Override
                    public void onOpen(DonationRequest r) {
                        startActivity(DonationDetailActivity.intent(HistoryActivity.this, r.donationId));
                    }
                });
        adapter.setViewerId(me);
        recycler.setAdapter(adapter);
        Anim.skeleton(recycler, 4);

        Async.run(this, () -> new Object[]{dao.getStats(me, role), dao.getHistory(me)}, r -> {
            ImpactStats stats = (ImpactStats) r[0];
            @SuppressWarnings("unchecked") List<DonationRequest> list = (List<DonationRequest>) r[1];
            TextView header = findViewById(R.id.tvHeader);
            header.setVisibility(View.VISIBLE);
            header.setText(donor
                    ? "You've given " + stats.itemsDonated + " item(s) across "
                    + stats.successfulDonations + " successful donation(s). Thank you!"
                    : "You've received " + stats.itemsDonated + " item(s) across "
                    + stats.successfulDonations + " completed request(s).");
            adapter.submit(list);
            UiUtils.showEmpty(findViewById(R.id.emptyView), recycler, list.isEmpty());
        });
    }
}
