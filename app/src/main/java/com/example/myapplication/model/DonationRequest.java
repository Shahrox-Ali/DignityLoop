package com.example.myapplication.model;

public class DonationRequest {
    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_APPROVED = "APPROVED";
    public static final String STATUS_REJECTED = "REJECTED";
    public static final String STATUS_CANCELLED = "CANCELLED";
    /** Donor confirmed the item was handed over: a successful donation. */
    public static final String STATUS_COMPLETED = "COMPLETED";

    public long id;
    public long donationId;
    public long receiverId;
    public long donorId;
    public int quantity;
    public String message;
    public String status;
    public long createdAt;
    public long updatedAt;

    // Joined, for display
    public String donationTitle;
    public String donationCategory;
    public boolean donationHasImage;
    public long donationUpdatedAt;
    public String receiverName;
    public String receiverPhone;
    public String donorName;
    public String donorPhone;

    public static String statusLabel(String status) {
        switch (status) {
            case STATUS_PENDING: return "Pending";
            case STATUS_APPROVED: return "Approved";
            case STATUS_REJECTED: return "Rejected";
            case STATUS_CANCELLED: return "Cancelled";
            case STATUS_COMPLETED: return "Completed";
            default: return status;
        }
    }
}
