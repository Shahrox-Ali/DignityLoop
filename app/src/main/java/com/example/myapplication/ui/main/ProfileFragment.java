package com.example.myapplication.ui.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;

import com.example.myapplication.R;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.User;
import com.example.myapplication.ui.auth.Navigator;
import com.example.myapplication.ui.common.UiUtils;
import com.example.myapplication.util.Formats;
import com.example.myapplication.util.Async;
import com.example.myapplication.util.SessionManager;
import com.example.myapplication.util.Validator;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.android.material.textfield.TextInputLayout;

public class ProfileFragment extends Fragment {

    private SessionManager session;
    private UserDao userDao;
    private View root;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        return inflater.inflate(R.layout.fragment_profile, container, false);
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        root = view;
        session = new SessionManager(requireContext());
        userDao = new UserDao();

        view.findViewById(R.id.btnEditProfile).setOnClickListener(v -> editProfile());
        view.findViewById(R.id.btnChangePassword).setOnClickListener(v -> changePassword());
        view.findViewById(R.id.btnHistory).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), HistoryActivity.class)));
        view.findViewById(R.id.btnNotifications).setOnClickListener(v ->
                startActivity(new Intent(requireContext(), NotificationsActivity.class)));
        view.findViewById(R.id.btnRules).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.rules_title)
                        .setMessage(R.string.rules_body)
                        .setPositiveButton("Got it", null)
                        .show());
        view.findViewById(R.id.btnLogout).setOnClickListener(v ->
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle("Log out?")
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.logout, (d, w) -> {
                            Navigator.logout(requireActivity());
                            requireActivity().finish();
                        })
                        .show());
        bind();
    }

    private User current;

    private void bind() {
        Async.run(this, () -> userDao.getById(session.getUserId()), u -> {
            if (u != null) show(u);
        });
    }

    private void show(User u) {
        current = u;
        ((TextView) root.findViewById(R.id.tvAvatar)).setText(
                u.name.isEmpty() ? "?" : u.name.substring(0, 1).toUpperCase());
        ((TextView) root.findViewById(R.id.tvName)).setText(u.name);
        ((TextView) root.findViewById(R.id.tvRole)).setText(User.roleLabel(u.role));
        ((TextView) root.findViewById(R.id.tvEmail)).setText(u.email);
        ((TextView) root.findViewById(R.id.tvPhone)).setText(u.phone);
        ((TextView) root.findViewById(R.id.tvCity)).setText(u.city);
        ((TextView) root.findViewById(R.id.tvJoined)).setText("Member since " + Formats.date(u.createdAt));
    }

    private void editProfile() {
        User u = current;
        if (u == null) return;
        View form = getLayoutInflater().inflate(R.layout.dialog_edit_profile, null);
        TextInputLayout name = form.findViewById(R.id.tilName);
        TextInputLayout phone = form.findViewById(R.id.tilPhone);
        TextInputLayout city = form.findViewById(R.id.tilCity);
        UiUtils.setText(name, u.name);
        UiUtils.setText(phone, u.phone);
        UiUtils.setText(city, u.city);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Edit profile")
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .show();
        // Override the click so the dialog stays open when validation fails.
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String n = UiUtils.text(name).trim();
            String p = UiUtils.text(phone).trim();
            String c = UiUtils.text(city).trim();
            boolean ok = UiUtils.check(name, Validator.name(n));
            ok &= UiUtils.check(phone, Validator.phone(p));
            ok &= UiUtils.check(city, Validator.required(c, "City"));
            if (!ok) return;
            v.setEnabled(false);
            Async.run(this, () -> userDao.updateProfile(u.id, n, p, c), done -> {
                session.updateName(n);
                dialog.dismiss();
                bind();
                Snackbar.make(root, "Profile updated", Snackbar.LENGTH_SHORT).show();
            }, error -> {
                v.setEnabled(true);
                UiUtils.check(city, error);
            });
        });
    }

    private void changePassword() {
        View form = getLayoutInflater().inflate(R.layout.dialog_change_password, null);
        TextInputLayout current = form.findViewById(R.id.tilCurrent);
        TextInputLayout newPw = form.findViewById(R.id.tilNew);
        TextInputLayout confirm = form.findViewById(R.id.tilConfirm);

        AlertDialog dialog = new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Change password")
                .setView(form)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.save, null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String cur = UiUtils.text(current);
            String np = UiUtils.text(newPw);
            boolean ok = UiUtils.check(current, cur.isEmpty() ? "Enter your current password" : null);
            ok &= UiUtils.check(newPw, Validator.password(np));
            ok &= UiUtils.check(confirm, Validator.confirmPassword(np, UiUtils.text(confirm)));
            if (!ok) return;
            v.setEnabled(false);
            Async.run(this, () -> userDao.changePassword(session.getUserId(), cur, np), error -> {
                v.setEnabled(true);
                if (error != null) {
                    UiUtils.check(current, error);
                    return;
                }
                dialog.dismiss();
                Snackbar.make(root, "Password changed", Snackbar.LENGTH_SHORT).show();
            }, error -> {
                v.setEnabled(true);
                UiUtils.check(current, error);
            });
        });
    }
}
