package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.inputmethod.EditorInfo;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.R;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Validator;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

public class LoginActivity extends AppCompatActivity {

    public static final String EXTRA_EMAIL = "email";

    private TextInputLayout tilEmail, tilPassword;
    private SessionManager session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), null, true);
        session = new SessionManager(this);

        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);

        String prefill = getIntent().getStringExtra(EXTRA_EMAIL);
        UiUtils.setText(tilEmail, prefill != null ? prefill : session.getLastEmail());

        findViewById(R.id.btnLogin).setOnClickListener(v -> attemptLogin());
        tilPassword.getEditText().setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });
        findViewById(R.id.btnGoRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
    }

    private void attemptLogin() {
        String email = UiUtils.text(tilEmail).trim();
        String password = UiUtils.text(tilPassword);
        boolean ok = UiUtils.check(tilEmail, Validator.email(email));
        ok &= UiUtils.check(tilPassword, password.isEmpty() ? "Password is required" : null);
        if (!ok) return;

        UserDao.LoginResult result = new UserDao(this).login(email, password);
        if (result.user == null) {
            Snackbar.make(findViewById(R.id.root), result.error, Snackbar.LENGTH_LONG).show();
            return;
        }
        session.login(result.user.id, result.user.role, result.user.name, result.user.email);
        Navigator.openHome(this, result.user.role);
        finish();
    }
}
