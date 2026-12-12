package com.example.myapplication.ui.main;

import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.ui.common.DonationAdapter;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.ui.donation.DonationDetailActivity;
import com.example.myapplication.util.Async;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;


/** Search and category filters over available donations. */
public class BrowseFragment extends Fragment {

    private DonationAdapter adapter;
    private EditText search;
    private ChipGroup chips;
    private RecyclerView recycler;
    private View empty;
    private TextView count;
    private String category = null;
    private final Runnable searchRunnable = this::load;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_browse, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        search = view.findViewById(R.id.etSearch);
        chips = view.findViewById(R.id.chipGroup);
        recycler = view.findViewById(R.id.recycler);
        empty = view.findViewById(R.id.emptyView);
        count = view.findViewById(R.id.tvCount);
        ((TextView) view.findViewById(R.id.tvEmptyTitle)).setText("No items found");
        ((TextView) view.findViewById(R.id.tvEmptyBody)).setText("Try another search or category.");

        adapter = new DonationAdapter(DonationAdapter.Mode.BROWSE, d ->
                startActivity(DonationDetailActivity.intent(requireContext(), d.id)));
        recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        recycler.setAdapter(adapter);
        Anim.skeleton(recycler, 5);

        addChip(getString(R.string.all), null, true);
        for (String c : Donation.CATEGORIES) addChip(c, c, false);

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                // Wait until typing pauses before querying the server.
                search.removeCallbacks(searchRunnable);
                search.postDelayed(searchRunnable, 350);
            }
        });
    }

    private void addChip(String label, String value, boolean checked) {
        Chip chip = UiUtils.addFilterChip(chips, label, checked);
        chip.setOnCheckedChangeListener((b, isChecked) -> {
            if (isChecked) {
                category = value;
                load();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();
        load();
    }

    private int loadSeq;

    private void load() {
        if (!isAdded()) return;
        String q = search.getText() == null ? "" : search.getText().toString();
        String cat = category;
        int seq = ++loadSeq; // ignore results of older searches that finish late
        Async.run(this, () -> new DonationDao().searchAvailable(q, cat, 200), list -> {
            if (seq != loadSeq) return;
            adapter.submit(list);
            count.setText(list.size() + (list.size() == 1 ? " item available" : " items available"));
            UiUtils.showEmpty(empty, recycler, list.isEmpty());
        });
    }
}
