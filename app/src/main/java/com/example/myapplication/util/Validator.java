package com.example.myapplication.util;

import java.util.regex.Pattern;

/** Pure-Java input validation (no Android dependencies, so it is unit-testable). */
public final class Validator {

    private static final Pattern EMAIL = Pattern.compile(
            "^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$");
    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9]{10,15}$");
    private static final Pattern NAME = Pattern.compile("^[\\p{L} .'-]{2,50}$");

    private Validator() {}

    /** @return an error message, or null if valid. */
    public static String name(String value) {
        if (isBlank(value)) return "Name is required";
        if (!NAME.matcher(value.trim()).matches()) return "Use 2–50 letters";
        return null;
    }

    public static String email(String value) {
        if (isBlank(value)) return "Email is required";
        if (!EMAIL.matcher(value.trim()).matches()) return "Enter a valid email";
        return null;
    }

    public static String phone(String value) {
        if (isBlank(value)) return "Phone is required";
        String digits = value.replaceAll("[\\s-]", "");
        if (!PHONE.matcher(digits).matches()) return "Enter 10–15 digits";
        return null;
    }

    public static String required(String value, String field) {
        if (isBlank(value)) return field + " is required";
        return null;
    }

    /** At least 8 chars with a letter and a digit. */
    public static String password(String value) {
        if (value == null || value.isEmpty()) return "Password is required";
        if (value.length() < 8) return "At least 8 characters";
        if (!value.matches(".*[A-Za-z].*")) return "Include at least one letter";
        if (!value.matches(".*[0-9].*")) return "Include at least one number";
        return null;
    }

    public static String confirmPassword(String password, String confirm) {
        if (confirm == null || confirm.isEmpty()) return "Confirm your password";
        if (!confirm.equals(password)) return "Passwords do not match";
        return null;
    }

    public static String title(String value) {
        if (isBlank(value)) return "Item name is required";
        if (value.trim().length() < 3) return "At least 3 characters";
        if (value.trim().length() > 60) return "At most 60 characters";
        return null;
    }

    public static String description(String value) {
        if (isBlank(value)) return "Description is required";
        if (value.trim().length() < 10) return "Describe the item in at least 10 characters";
        return null;
    }

    public static String quantity(String value, int min, int max) {
        if (isBlank(value)) return "Quantity is required";
        try {
            int q = Integer.parseInt(value.trim());
            if (q < min) return "Must be at least " + min;
            if (q > max) return "Must be at most " + max;
            return null;
        } catch (NumberFormatException e) {
            return "Enter a whole number";
        }
    }

    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
