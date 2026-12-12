package com.example.myapplication.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.ImpactStats;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.common.DonationAdapter;
import com.example.myapplication.ui.donation.AddEditDonationActivity;
import com.example.myapplication.ui.donation.DonationDetailActivity;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.button.MaterialButton;

import java.util.List;

public class HomeFragment extends Fragment {

    private SessionManager session;
    private DonationAdapter recentAdapter;
    private View root;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_home, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        root = view;
        session = new SessionManager(requireContext());
        boolean donor = User.ROLE_DONOR.equals(session.getRole());

        String first = session.getName().split(" ")[0];
        ((TextView) view.findViewById(R.id.tvGreeting)).setText("Hello, " + first + "!");
        ((TextView) view.findViewById(R.id.tvIntro)).setText(donor
                ? "Your unused items can change someone's day. Share clothes, books, toys and more, for free."
                : "Find clothes, books, school bags and essentials shared freely by your community.");
        MaterialButton action = view.findViewById(R.id.btnPrimaryAction);
        if (donor) {
            action.setText(R.string.add_donation);
            action.setIconResource(R.drawable.ic_add);
            action.setOnClickListener(v ->
                    startActivity(new Intent(requireContext(), AddEditDonationActivity.class)));
        } else {
            action.setText("Browse items");
            action.setIconResource(R.drawable.ic_search);
            action.setOnClickListener(v -> openBrowse());
        }

        recentAdapter = new DonationAdapter(DonationAdapter.Mode.BROWSE, d ->
                startActivity(DonationDetailActivity.intent(requireContext(), d.id)));
        RecyclerView rv = view.findViewById(R.id.rvRecent);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(recentAdapter);
        Anim.skeleton(rv, 3);
        view.findViewById(R.id.btnSeeAll).setOnClickListener(v -> openBrowse());
    }

    private void openBrowse() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).selectTab(R.id.nav_browse);
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    /** Everything the home tab shows, fetched together in the background. */
    private static class HomeData {
        ImpactStats mine, all;
        List<Donation> recent;
    }

    private void load() {
        long me = session.getUserId();
        String role = session.getRole();
        Async.run(this, () -> {
            RequestDao requests = new RequestDao();
            HomeData d = new HomeData();
            d.mine = requests.getStats(me, role);
            d.all = requests.getStats(-1, null);
            d.recent = new DonationDao().searchAvailable(null, null, 5);
            return d;
        }, d -> {
            if (User.ROLE_DONOR.equals(role)) {
                stat(R.id.statMine1, d.mine.listings, "Listings");
                stat(R.id.statMine2, d.mine.itemsDonated, "Items donated");
                stat(R.id.statMine3, d.mine.pendingRequests, "Pending requests");
            } else {
                stat(R.id.statMine1, d.mine.pendingRequests, "Pending requests");
                stat(R.id.statMine2, d.mine.itemsDonated, "Items received");
                stat(R.id.statMine3, d.mine.successfulDonations, "Completed");
            }
            stat(R.id.statAll1, d.all.itemsDonated, "Items donated");
            stat(R.id.statAll2, d.all.successfulDonations, "Successful donations");
            stat(R.id.statAll3, d.all.listings, "Listings");
            recentAdapter.submit(d.recent);
            Anim.reveal(root.findViewById(R.id.rvRecent));
            root.findViewById(R.id.tvNoRecent).setVisibility(d.recent.isEmpty() ? View.VISIBLE : View.GONE);
        });
    }

    private void stat(int includeId, int value, String label) {
        View v = root.findViewById(includeId);
        Anim.countUp(v.findViewById(R.id.tvValue), value);
        ((TextView) v.findViewById(R.id.tvLabel)).setText(label);
    }
}
