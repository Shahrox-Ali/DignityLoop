package com.example.myapplication.ui.auth;

import android.os.Bundle;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.R;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Validator;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.checkbox.MaterialCheckBox;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

public class RegisterActivity extends AppCompatActivity {

    private TextInputLayout tilName, tilEmail, tilPhone, tilCity, tilPassword, tilConfirm;
    private MaterialButtonToggleGroup roleToggle;
    private MaterialCheckBox cbRules;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_register);
        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), findViewById(R.id.toolbar), true);
        UiUtils.setupToolbar(this, findViewById(R.id.toolbar), getString(R.string.register), true);

        tilName = findViewById(R.id.tilName);
        tilEmail = findViewById(R.id.tilEmail);
        tilPhone = findViewById(R.id.tilPhone);
        tilCity = findViewById(R.id.tilCity);
        tilPassword = findViewById(R.id.tilPassword);
        tilConfirm = findViewById(R.id.tilConfirm);
        roleToggle = findViewById(R.id.roleToggle);
        cbRules = findViewById(R.id.cbRules);

        TextView roleDesc = findViewById(R.id.tvRoleDesc);
        roleToggle.addOnButtonCheckedListener((group, checkedId, isChecked) -> {
            if (isChecked) {
                roleDesc.setText(checkedId == R.id.btnRoleDonor
                        ? R.string.role_donor_desc : R.string.role_receiver_desc);
            }
        });

        findViewById(R.id.btnRegister).setOnClickListener(v -> attemptRegister());
        findViewById(R.id.btnGoLogin).setOnClickListener(v -> finish());
    }

    private void attemptRegister() {
        String name = UiUtils.text(tilName).trim();
        String email = UiUtils.text(tilEmail).trim();
        String phone = UiUtils.text(tilPhone).trim();
        String city = UiUtils.text(tilCity).trim();
        String password = UiUtils.text(tilPassword);
        String confirm = UiUtils.text(tilConfirm);

        boolean ok = UiUtils.check(tilName, Validator.name(name));
        ok &= UiUtils.check(tilEmail, Validator.email(email));
        ok &= UiUtils.check(tilPhone, Validator.phone(phone));
        ok &= UiUtils.check(tilCity, Validator.required(city, "City"));
        ok &= UiUtils.check(tilPassword, Validator.password(password));
        ok &= UiUtils.check(tilConfirm, Validator.confirmPassword(password, confirm));
        if (!ok) return;
        if (!cbRules.isChecked()) {
            Snackbar.make(findViewById(R.id.root), "Please accept the community rules",
                    Snackbar.LENGTH_LONG).show();
            return;
        }

        UserDao dao = new UserDao(this);
        if (dao.emailExists(email)) {
            UiUtils.check(tilEmail, "An account with this email already exists");
            return;
        }
        String role = roleToggle.getCheckedButtonId() == R.id.btnRoleReceiver
                ? User.ROLE_RECEIVER : User.ROLE_DONOR;
        View button = findViewById(R.id.btnRegister);
        Anim.buttonLoading(button, true);
        Async.run(this, () -> new UserDao().register(name, email, phone, city, password, role), id -> {
            Anim.buttonLoading(button, false);
            if (id <= 0) {
                UiUtils.check(tilEmail, "An account with this email already exists");
                return;
            }
            new SessionManager(this).login(id, role, name, email.toLowerCase());
            Toast.makeText(this, "Welcome to DignityLoop, " + name + "!", Toast.LENGTH_SHORT).show();
            Navigator.openHome(this, role);
            finish();
        }, error -> {
            Anim.buttonLoading(button, false);
            Snackbar.make(findViewById(R.id.root), error, Snackbar.LENGTH_LONG).show();
        });
    }
}
