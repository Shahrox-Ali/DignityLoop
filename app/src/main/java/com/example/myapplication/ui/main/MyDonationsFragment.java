package com.example.myapplication.ui.main;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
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
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.ui.common.DonationAdapter;
import com.example.myapplication.ui.common.RequestActions;
import com.example.myapplication.ui.common.RequestAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.ui.donation.AddEditDonationActivity;
import com.example.myapplication.ui.donation.DonationDetailActivity;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.tabs.TabLayout;

import java.util.List;

/** Donor's listings and the requests received on them. */
public class MyDonationsFragment extends Fragment {

    private static final int TAB_LISTINGS = 0;
    private static final int TAB_REQUESTS = 1;

    private SessionManager session;
    private TabLayout tabs;
    private RecyclerView recycler;
    private View empty;
    private TextView emptyTitle, emptyBody;
    private ImageView emptyIcon;
    private DonationAdapter listingAdapter;
    private RequestAdapter requestAdapter;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_my_donations, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new SessionManager(requireContext());
        tabs = view.findViewById(R.id.tabs);
        recycler = view.findViewById(R.id.recycler);
        Anim.skeleton(recycler, 4);
        empty = view.findViewById(R.id.emptyView);
        emptyTitle = view.findViewById(R.id.tvEmptyTitle);
        emptyBody = view.findViewById(R.id.tvEmptyBody);
        emptyIcon = view.findViewById(R.id.ivEmpty);
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));

        listingAdapter = new DonationAdapter(DonationAdapter.Mode.OWNER, new DonationAdapter.Listener() {
            @Override
            public void onOpen(Donation d) {
                startActivity(DonationDetailActivity.intent(requireContext(), d.id));
            }

            @Override
            public void onEdit(Donation d) {
                startActivity(AddEditDonationActivity.editIntent(requireContext(), d.id));
            }

            @Override
            public void onDelete(Donation d) {
                confirmDelete(d);
            }
        });

        RequestActions actions = new RequestActions(requireActivity(), view, this::load);
        requestAdapter = new RequestAdapter(RequestAdapter.Mode.DONOR, new RequestAdapter.Listener() {
            @Override
            public void onOpen(DonationRequest r) {
                startActivity(DonationDetailActivity.intent(requireContext(), r.donationId));
            }

            @Override
            public void onApprove(DonationRequest r) {
                actions.approve(r);
            }

            @Override
            public void onReject(DonationRequest r) {
                actions.reject(r);
            }

            @Override
            public void onComplete(DonationRequest r) {
                actions.complete(r);
            }
        });

        tabs.addTab(tabs.newTab().setText("My listings"));
        tabs.addTab(tabs.newTab().setText("Requests"));
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override public void onTabSelected(TabLayout.Tab tab) { load(); }
            @Override public void onTabUnselected(TabLayout.Tab tab) {}
            @Override public void onTabReselected(TabLayout.Tab tab) {}
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        if (!isAdded()) return;
        long me = session.getUserId();
        boolean requestsTab = tabs.getSelectedTabPosition() == TAB_REQUESTS;
        Async.run(this, () -> {
            Object[] r = new Object[2];
            r[0] = new RequestDao().getForDonor(me);
            r[1] = requestsTab ? null : new DonationDao().getByDonor(me);
            return r;
        }, r -> {
            @SuppressWarnings("unchecked") List<DonationRequest> requests = (List<DonationRequest>) r[0];
            int pending = 0;
            for (DonationRequest q : requests) {
                if (DonationRequest.STATUS_PENDING.equals(q.status)) pending++;
            }
            TabLayout.Tab reqTab = tabs.getTabAt(TAB_REQUESTS);
            if (reqTab != null) reqTab.setText(pending > 0 ? "Requests (" + pending + ")" : "Requests");
            if (tabs.getSelectedTabPosition() != (requestsTab ? TAB_REQUESTS : TAB_LISTINGS)) return;

            if (requestsTab) {
                recycler.setAdapter(requestAdapter);
                requestAdapter.submit(requests);
                emptyIcon.setImageResource(R.drawable.ic_inbox);
                emptyTitle.setText("No requests yet");
                emptyBody.setText("When receivers request your items, you can approve or decline them here.");
                UiUtils.showEmpty(empty, recycler, requests.isEmpty());
            } else {
                @SuppressWarnings("unchecked") List<Donation> mine = (List<Donation>) r[1];
                recycler.setAdapter(listingAdapter);
                listingAdapter.submit(mine);
                emptyIcon.setImageResource(R.drawable.ic_heart);
                emptyTitle.setText("You haven't donated anything yet");
                emptyBody.setText("Tap \"Donate an item\" to share clothes, books, toys and more.");
                UiUtils.showEmpty(empty, recycler, mine.isEmpty());
            }
        });
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).refreshBadge();
    }

    private void confirmDelete(Donation d) {
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Delete listing?")
                .setMessage("\"" + d.title + "\" will be removed. Receivers with pending requests will be notified.")
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.delete, (dlg, w) -> Async.run(this,
                        () -> new DonationDao().delete(d.id), error -> {
                    if (error != null) {
                        new MaterialAlertDialogBuilder(requireContext())
                                .setTitle("Can't delete")
                                .setMessage(error)
                                .setPositiveButton("OK", null)
                                .show();
                    } else {
                        Snackbar.make(requireView(), "Listing deleted", Snackbar.LENGTH_SHORT).show();
                        load();
                    }
                }))
                .show();
    }
}
