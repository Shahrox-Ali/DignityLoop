package com.example.myapplication.model;

public class Donation {
    public static final String STATUS_AVAILABLE = "AVAILABLE";
    /** All units have been claimed by approved requests. */
    public static final String STATUS_CLAIMED = "CLAIMED";
    /** Removed by an admin for breaking the listing rules. */
    public static final String STATUS_REMOVED = "REMOVED";

    public static final String[] CATEGORIES = {
            "Clothes", "Shoes", "Books", "School Bags", "Toys", "Household Essentials"
    };

    /** Damaged, dirty or unusable items are not accepted, so only these conditions exist. */
    public static final String[] CONDITIONS = {"New", "Like New", "Gently Used"};

    public long id;
    public long donorId;
    public String donorName;
    public String title;
    public String category;
    public String description;
    public int quantity;
    public int availableQuantity;
    public String condition;
    /** True when a photo is stored online for this listing. */
    public boolean hasImage;
    public String location;
    public String status;
    public int reportCount;
    public long createdAt;
    public long updatedAt;

    public boolean isAvailable() {
        return STATUS_AVAILABLE.equals(status) && availableQuantity > 0;
    }

    public static String statusLabel(String status) {
        if (STATUS_AVAILABLE.equals(status)) return "Available";
        if (STATUS_CLAIMED.equals(status)) return "Fully claimed";
        if (STATUS_REMOVED.equals(status)) return "Removed by admin";
        return status;
    }
}
