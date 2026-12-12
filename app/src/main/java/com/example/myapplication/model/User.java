package com.example.myapplication.model;

public class User {
    public static final String ROLE_DONOR = "DONOR";
    public static final String ROLE_RECEIVER = "RECEIVER";
    public static final String ROLE_ADMIN = "ADMIN";

    public long id;
    public String name;
    public String email;
    public String phone;
    public String city;
    public String role;
    public boolean active;
    public long createdAt;

    public boolean isDonor() {
        return ROLE_DONOR.equals(role);
    }

    public boolean isReceiver() {
        return ROLE_RECEIVER.equals(role);
    }

    public boolean isAdmin() {
        return ROLE_ADMIN.equals(role);
    }

    public static String roleLabel(String role) {
        if (ROLE_DONOR.equals(role)) return "Donor";
        if (ROLE_RECEIVER.equals(role)) return "Receiver";
        if (ROLE_ADMIN.equals(role)) return "Admin";
        return role;
    }
}
