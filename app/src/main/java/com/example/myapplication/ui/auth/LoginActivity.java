package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;

import androidx.appcompat.app.AppCompatActivity;

import com.example.myapplication.R;
import com.example.myapplication.ui.common.Anim;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Validator;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

public class LoginActivity extends AppCompatActivity {

    private TextInputLayout tilEmail, tilPassword;
    private View btnLogin;
    private SessionManager session;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_login);
        UiUtils.setupEdgeToEdge(this, findViewById(R.id.root), null, true);
        session = new SessionManager(this);

        tilEmail = findViewById(R.id.tilEmail);
        tilPassword = findViewById(R.id.tilPassword);
        btnLogin = findViewById(R.id.btnLogin);
        UiUtils.setText(tilEmail, session.getLastEmail());

        btnLogin.setOnClickListener(v -> attemptLogin());
        tilPassword.getEditText().setOnEditorActionListener((v, actionId, e) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });
        if (savedInstanceState == null) {
            ViewGroup content = findViewById(R.id.root);
            animateChildren(content);
        }
        findViewById(R.id.btnGoRegister).setOnClickListener(v ->
                startActivity(new Intent(this, RegisterActivity.class)));
    }

    /** Staggered entrance: each block of the screen rises into place in turn. */
    private static void animateChildren(ViewGroup group) {
        ViewGroup target = group;
        while (target.getChildCount() == 1 && target.getChildAt(0) instanceof ViewGroup) {
            target = (ViewGroup) target.getChildAt(0);
        }
        for (int i = 0; i < target.getChildCount(); i++) Anim.enter(target.getChildAt(i), 80L * i);
    }

    private void attemptLogin() {
        String email = UiUtils.text(tilEmail).trim();
        String password = UiUtils.text(tilPassword);
        boolean ok = UiUtils.check(tilEmail, Validator.email(email));
        ok &= UiUtils.check(tilPassword, password.isEmpty() ? "Password is required" : null);
        if (!ok) return;

        Anim.buttonLoading(btnLogin, true);
        Async.run(this, () -> new UserDao().login(email, password), result -> {
            Anim.buttonLoading(btnLogin, false);
            if (result.user == null) {
                Snackbar.make(findViewById(R.id.root), result.error, Snackbar.LENGTH_LONG).show();
                return;
            }
            session.login(result.user.id, result.user.role, result.user.name, result.user.email);
            Navigator.openHome(this, result.user.role);
            finish();
        }, error -> {
            Anim.buttonLoading(btnLogin, false);
            Snackbar.make(findViewById(R.id.root), error, Snackbar.LENGTH_LONG).show();
        });
    }
}
