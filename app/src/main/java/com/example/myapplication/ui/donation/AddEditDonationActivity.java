package com.example.myapplication.ui.donation;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.PickVisualMediaRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.ImageUtils;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Validator;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputLayout;

import java.util.Arrays;

/** Donors create a new listing or edit one of their own. */
public class AddEditDonationActivity extends AppCompatActivity {

    private static final String EXTRA_ID = "donation_id";
    private static final String STATE_NEW_IMAGE = "new_image";

    public static Intent editIntent(Context c, long donationId) {
        return new Intent(c, AddEditDonationActivity.class).putExtra(EXTRA_ID, donationId);
    }

    private TextInputLayout tilTitle, tilCategory, tilDescription, tilQuantity, tilLocation;
    private MaterialAutoCompleteTextView acCategory;
    private ChipGroup chipCondition;
    private MaterialCheckBox cbQuality;
    private ImageView ivPhoto;
    private View photoPlaceholder, btnChangePhoto;

    private SessionManager session;
    private DonationDao dao;
    private Donation editing;
    /** Photo picked in this session, compressed and ready to upload. */
    private Uri newPhotoUri;
    private DonationDao.Photo newPhoto;
    private View btnSave;

    private final ActivityResultLauncher<PickVisualMediaRequest> pickPhoto =
            registerForActivityResult(new ActivityResultContracts.PickVisualMedia(), this::onPhotoPicked);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        session = new SessionManager(this);
        if (!User.ROLE_DONOR.equals(session.getRole())) {
            Toast.makeText(this, "Only donors can post items", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        setContentView(R.layout.activity_add_edit_donation);
        dao = new DonationDao();
        long id = getIntent().getLongExtra(EXTRA_ID, -1);

        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), findViewById(R.id.toolbar), true);
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar),
                getString(id > 0 ? R.string.edit_donation : R.string.add_donation), true);

        tilTitle = findViewById(R.id.tilTitle);
        tilCategory = findViewById(R.id.tilCategory);
        tilDescription = findViewById(R.id.tilDescription);
        tilQuantity = findViewById(R.id.tilQuantity);
        tilLocation = findViewById(R.id.tilLocation);
        acCategory = findViewById(R.id.acCategory);
        chipCondition = findViewById(R.id.chipCondition);
        cbQuality = findViewById(R.id.cbQuality);
        ivPhoto = findViewById(R.id.ivPhoto);
        photoPlaceholder = findViewById(R.id.photoPlaceholder);
        btnChangePhoto = findViewById(R.id.btnChangePhoto);
        btnSave = findViewById(R.id.btnSave);

        acCategory.setAdapter(new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, Donation.CATEGORIES));
        for (String c : Donation.CONDITIONS) {
            Chip chip = UiUtils.addFilterChip(chipCondition, c, false);
            chip.setTag(c);
            chip.setOnCheckedChangeListener((b, checked) -> {
                if (checked) findViewById(R.id.tvConditionError).setVisibility(View.GONE);
            });
        }

        View.OnClickListener pick = v -> pickPhoto.launch(new PickVisualMediaRequest.Builder()
                .setMediaType(ActivityResultContracts.PickVisualMedia.ImageOnly.INSTANCE)
                .build());
        findViewById(R.id.photoFrame).setOnClickListener(pick);
        btnChangePhoto.setOnClickListener(pick);
        btnSave.setOnClickListener(v -> save());
        showPhoto(false);

        boolean restoring = savedInstanceState != null;
        if (restoring) {
            String uri = savedInstanceState.getString(STATE_NEW_IMAGE);
            if (uri != null) onPhotoPicked(Uri.parse(uri));
        }
        if (id > 0) {
            btnSave.setEnabled(false);
            Async.run(this, () -> dao.getById(id), d -> {
                if (d == null || d.donorId != session.getUserId()) {
                    Toast.makeText(this, "Listing not found", Toast.LENGTH_SHORT).show();
                    finish();
                    return;
                }
                editing = d;
                btnSave.setEnabled(true);
                if (!restoring) fill(d);
                if (newPhotoUri == null && d.hasImage) {
                    showPhoto(true);
                    ImageUtils.loadDonationPhoto(ivPhoto, d.id, true, d.updatedAt, false);
                }
            });
        } else if (!restoring) {
            Async.run(this, () -> new UserDao().getById(session.getUserId()), me -> {
                if (me != null && UiUtils.text(tilLocation).isEmpty()) UiUtils.setText(tilLocation, me.city);
            }, error -> { });
        }
    }

    private void fill(Donation d) {
        UiUtils.setText(tilTitle, d.title);
        acCategory.setText(d.category, false);
        for (int i = 0; i < chipCondition.getChildCount(); i++) {
            Chip chip = (Chip) chipCondition.getChildAt(i);
            chip.setChecked(d.condition.equals(chip.getTag()));
        }
        UiUtils.setText(tilDescription, d.description);
        UiUtils.setText(tilQuantity, String.valueOf(d.quantity));
        UiUtils.setText(tilLocation, d.location);
        cbQuality.setChecked(true);
        ((com.google.android.material.button.MaterialButton) btnSave).setText(R.string.save);
    }

    private void onPhotoPicked(Uri uri) {
        if (uri == null) return;
        Context app = getApplicationContext();
        Async.run(this, () -> ImageUtils.preparePhoto(app, uri), photo -> {
            newPhotoUri = uri;
            newPhoto = photo;
            showPhoto(true);
            ImageUtils.showBitmap(ivPhoto, ImageUtils.decode(photo.full));
        }, error -> Snackbar.make(findViewById(R.id.root), "Couldn't load that photo",
                Snackbar.LENGTH_SHORT).show());
    }

    private void showPhoto(boolean has) {
        ivPhoto.setVisibility(has ? View.VISIBLE : View.GONE);
        photoPlaceholder.setVisibility(has ? View.GONE : View.VISIBLE);
        btnChangePhoto.setVisibility(has ? View.VISIBLE : View.GONE);
    }

    private String selectedCondition() {
        int id = chipCondition.getCheckedChipId();
        if (id == View.NO_ID) return null;
        Object tag = findViewById(id).getTag();
        return tag != null ? tag.toString() : null;
    }

    private void save() {
        String title = UiUtils.text(tilTitle).trim();
        String category = acCategory.getText().toString();
        String condition = selectedCondition();
        String description = UiUtils.text(tilDescription).trim();
        String qtyText = UiUtils.text(tilQuantity).trim();

        boolean ok = UiUtils.check(tilTitle, Validator.title(title));
        ok &= UiUtils.check(tilCategory,
                Arrays.asList(Donation.CATEGORIES).contains(category) ? null : "Choose a category");
        findViewById(R.id.tvConditionError).setVisibility(condition == null ? View.VISIBLE : View.GONE);
        ok &= condition != null;
        ok &= UiUtils.check(tilDescription, Validator.description(description));
        ok &= UiUtils.check(tilQuantity, Validator.quantity(qtyText, 1, 999));
        if (!ok) return;
        if (!cbQuality.isChecked()) {
            Snackbar.make(findViewById(R.id.root),
                    "Only clean, undamaged, usable items can be donated. Please confirm.",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        Donation d = new Donation();
        if (editing != null) d.id = editing.id;
        d.donorId = session.getUserId();
        d.title = title;
        d.category = category;
        d.condition = condition;
        d.description = description;
        d.quantity = Integer.parseInt(qtyText);
        d.location = UiUtils.text(tilLocation).trim();
        DonationDao.Photo photo = newPhoto;
        boolean isEdit = editing != null;

        Anim.buttonLoading(btnSave, true);
        Async.run(this, () -> isEdit ? dao.update(d, photo) : (dao.insert(d, photo) > 0 ? null : "Couldn't save. Try again."),
                error -> {
                    Anim.buttonLoading(btnSave, false);
                    if (error != null) {
                        UiUtils.check(tilQuantity, error.contains("quantity") ? error : null);
                        Snackbar.make(findViewById(R.id.root), error, Snackbar.LENGTH_LONG).show();
                        return;
                    }
                    Toast.makeText(this, isEdit ? "Listing updated" : "Thank you! Your donation is live.",
                            Toast.LENGTH_SHORT).show();
                    finish();
                }, error -> {
                    Anim.buttonLoading(btnSave, false);
                    Snackbar.make(findViewById(R.id.root), error, Snackbar.LENGTH_LONG).show();
                });
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (newPhotoUri != null) outState.putString(STATE_NEW_IMAGE, newPhotoUri.toString());
    }
}
