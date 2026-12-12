package com.example.myapplication.ui.main;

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
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.ui.common.RequestActions;
import com.example.myapplication.ui.common.RequestAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.ui.donation.DonationDetailActivity;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;

import java.util.ArrayList;
import java.util.List;

/** Receiver's requests with status filters. */
public class MyRequestsFragment extends Fragment {

    private static final String[][] FILTERS = {
            {"All", null},
            {"Pending", DonationRequest.STATUS_PENDING},
            {"Approved", DonationRequest.STATUS_APPROVED},
            {"Completed", DonationRequest.STATUS_COMPLETED},
            {"Closed", "CLOSED"},
    };

    private SessionManager session;
    private RequestAdapter adapter;
    private RecyclerView recycler;
    private View empty;
    private String filter = null;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_my_requests, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        session = new SessionManager(requireContext());
        recycler = view.findViewById(R.id.recycler);
        empty = view.findViewById(R.id.emptyView);
        ((TextView) view.findViewById(R.id.tvEmptyTitle)).setText("No requests here");
        ((TextView) view.findViewById(R.id.tvEmptyBody))
                .setText("Browse available items and request what you need.");

        RequestActions actions = new RequestActions(requireActivity(), view, this::load);
        adapter = new RequestAdapter(RequestAdapter.Mode.RECEIVER, new RequestAdapter.Listener() {
            @Override
            public void onOpen(DonationRequest r) {
                startActivity(DonationDetailActivity.intent(requireContext(), r.donationId));
            }

            @Override
            public void onCancel(DonationRequest r) {
                actions.cancel(r);
            }
        });
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(adapter);
        Anim.skeleton(recycler, 4);

        ChipGroup chips = view.findViewById(R.id.chipGroup);
        for (int i = 0; i < FILTERS.length; i++) {
            String value = FILTERS[i][1];
            Chip chip = UiUtils.addFilterChip(chips, FILTERS[i][0], i == 0);
            chip.setOnCheckedChangeListener((b, checked) -> {
                if (checked) {
                    filter = value;
                    load();
                }
            });
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private void load() {
        if (!isAdded()) return;
        String f = filter;
        Async.run(this, () -> new RequestDao().getForReceiver(session.getUserId()),
                all -> show(all, f));
        if (getActivity() instanceof MainActivity) ((MainActivity) getActivity()).refreshBadge();
    }

    private void show(List<DonationRequest> all, String filter) {
        List<DonationRequest> shown = new ArrayList<>();
        for (DonationRequest r : all) {
            if (filter == null
                    || filter.equals(r.status)
                    || ("CLOSED".equals(filter) && (DonationRequest.STATUS_REJECTED.equals(r.status)
                    || DonationRequest.STATUS_CANCELLED.equals(r.status)))) {
                shown.add(r);
            }
        }
        adapter.submit(shown);
        UiUtils.showEmpty(empty, recycler, shown.isEmpty());
    }
}
