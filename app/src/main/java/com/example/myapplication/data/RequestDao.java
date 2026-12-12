package com.example.myapplication.data;

import static com.example.myapplication.data.DatabaseHelper.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.ImpactStats;

import java.util.ArrayList;
import java.util.List;

/**
 * Request lifecycle: PENDING -> APPROVED -> COMPLETED, or PENDING -> REJECTED / CANCELLED.
 * Approving a request reserves units from the donation's available quantity.
 */
public class RequestDao {

    private static final String SELECT_JOINED =
            "SELECT r.*, d." + D_TITLE + " AS d_title, d." + D_CATEGORY + " AS d_category, d."
                    + D_IMAGE + " AS d_image, "
                    + "ru." + U_NAME + " AS r_name, ru." + U_PHONE + " AS r_phone, "
                    + "du." + U_NAME + " AS du_name, du." + U_PHONE + " AS du_phone "
                    + "FROM " + T_REQUESTS + " r "
                    + "JOIN " + T_DONATIONS + " d ON d." + D_ID + " = r." + R_DONATION_ID + " "
                    + "JOIN " + T_USERS + " ru ON ru." + U_ID + " = r." + R_RECEIVER_ID + " "
                    + "JOIN " + T_USERS + " du ON du." + U_ID + " = r." + R_DONOR_ID + " ";

    private final DatabaseHelper helper;
    private final DonationDao donationDao;

    public RequestDao(Context context) {
        helper = DatabaseHelper.getInstance(context);
        donationDao = new DonationDao(context);
    }

    /** @return null on success, or an error message. */
    public String create(long donationId, long receiverId, int quantity, String message) {
        Donation d = donationDao.getById(donationId);
        if (d == null) return "This item no longer exists";
        if (!d.isAvailable()) return "This item is no longer available";
        if (d.donorId == receiverId) return "You can't request your own donation";
        if (quantity < 1) return "Request at least 1 item";
        if (quantity > d.availableQuantity) {
            return "Only " + d.availableQuantity + " available";
        }
        if (getActiveRequestFor(donationId, receiverId) != null) {
            return "You already have an open request for this item";
        }
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            ContentValues cv = new ContentValues();
            cv.put(R_DONATION_ID, donationId);
            cv.put(R_RECEIVER_ID, receiverId);
            cv.put(R_DONOR_ID, d.donorId);
            cv.put(R_QUANTITY, quantity);
            cv.put(R_MESSAGE, message == null ? "" : message.trim());
            cv.put(R_STATUS, DonationRequest.STATUS_PENDING);
            cv.put(R_CREATED, now);
            cv.put(R_UPDATED, now);
            db.insert(T_REQUESTS, null, cv);
            NotificationDao.insert(db, d.donorId, "New request",
                    "Someone requested " + quantity + " × \"" + d.title + "\". Review it in My Donations.");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return null;
    }

    /** A pending or approved request by this receiver for this donation, if any. */
    public DonationRequest getActiveRequestFor(long donationId, long receiverId) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(SELECT_JOINED
                        + "WHERE r." + R_DONATION_ID + " = ? AND r." + R_RECEIVER_ID + " = ? AND r."
                        + R_STATUS + " IN (?, ?) LIMIT 1",
                new String[]{String.valueOf(donationId), String.valueOf(receiverId),
                        DonationRequest.STATUS_PENDING, DonationRequest.STATUS_APPROVED})) {
            return c.moveToFirst() ? fromCursor(c) : null;
        }
    }

    /** @return null on success, or an error message. */
    public String approve(long requestId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            DonationRequest r = getById(requestId);
            if (r == null) return "Request not found";
            if (!DonationRequest.STATUS_PENDING.equals(r.status)) return "Request is no longer pending";
            Donation d = donationDao.getById(r.donationId);
            if (d == null || Donation.STATUS_REMOVED.equals(d.status)) return "Listing is no longer active";
            if (r.quantity > d.availableQuantity) {
                return "Only " + d.availableQuantity + " left; this request asks for " + r.quantity;
            }
            int remaining = d.availableQuantity - r.quantity;
            long now = System.currentTimeMillis();

            ContentValues dv = new ContentValues();
            dv.put(D_AVAILABLE, remaining);
            dv.put(D_STATUS, remaining > 0 ? Donation.STATUS_AVAILABLE : Donation.STATUS_CLAIMED);
            dv.put(D_UPDATED, now);
            db.update(T_DONATIONS, dv, D_ID + " = ?", new String[]{String.valueOf(d.id)});

            setStatus(db, requestId, DonationRequest.STATUS_APPROVED, now);
            NotificationDao.insert(db, r.receiverId, "Request approved",
                    "Your request for \"" + d.title + "\" was approved. Contact the donor"
                            + (r.donorPhone != null && !r.donorPhone.isEmpty()
                            ? " at " + r.donorPhone : "") + " to arrange pickup.");

            // Close other pending requests that can no longer be fulfilled.
            try (Cursor c = db.query(T_REQUESTS, new String[]{R_ID, R_RECEIVER_ID, R_QUANTITY},
                    R_DONATION_ID + " = ? AND " + R_STATUS + " = ?",
                    new String[]{String.valueOf(d.id), DonationRequest.STATUS_PENDING},
                    null, null, null)) {
                while (c.moveToNext()) {
                    if (c.getInt(2) > remaining) {
                        setStatus(db, c.getLong(0), DonationRequest.STATUS_REJECTED, now);
                        NotificationDao.insert(db, c.getLong(1), "Request closed",
                                "\"" + d.title + "\" was claimed by someone else.");
                    }
                }
            }
            db.setTransactionSuccessful();
            return null;
        } finally {
            db.endTransaction();
        }
    }

    public String reject(long requestId) {
        DonationRequest r = getById(requestId);
        if (r == null) return "Request not found";
        if (!DonationRequest.STATUS_PENDING.equals(r.status)) return "Request is no longer pending";
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            setStatus(db, requestId, DonationRequest.STATUS_REJECTED, System.currentTimeMillis());
            NotificationDao.insert(db, r.receiverId, "Request declined",
                    "Your request for \"" + r.donationTitle + "\" was declined by the donor.");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return null;
    }

    /** Receiver withdraws a pending request. */
    public String cancel(long requestId) {
        DonationRequest r = getById(requestId);
        if (r == null) return "Request not found";
        if (!DonationRequest.STATUS_PENDING.equals(r.status)) {
            return "Only pending requests can be cancelled";
        }
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            setStatus(db, requestId, DonationRequest.STATUS_CANCELLED, System.currentTimeMillis());
            NotificationDao.insert(db, r.donorId, "Request cancelled",
                    r.receiverName + " cancelled their request for \"" + r.donationTitle + "\".");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return null;
    }

    /** Donor confirms the approved item was handed over. */
    public String complete(long requestId) {
        DonationRequest r = getById(requestId);
        if (r == null) return "Request not found";
        if (!DonationRequest.STATUS_APPROVED.equals(r.status)) {
            return "Only approved requests can be completed";
        }
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            setStatus(db, requestId, DonationRequest.STATUS_COMPLETED, System.currentTimeMillis());
            NotificationDao.insert(db, r.receiverId, "Donation completed",
                    "\"" + r.donationTitle + "\" was marked as handed over. Thank you for being part of DignityLoop!");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return null;
    }

    /** Admin deletes a request. If it was approved, its units go back to the listing. */
    public void deleteByAdmin(long requestId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            DonationRequest r = getById(requestId);
            if (r == null) return;
            if (DonationRequest.STATUS_APPROVED.equals(r.status)) {
                Donation d = donationDao.getById(r.donationId);
                if (d != null) {
                    int available = d.availableQuantity + r.quantity;
                    ContentValues dv = new ContentValues();
                    dv.put(D_AVAILABLE, available);
                    if (!Donation.STATUS_REMOVED.equals(d.status)) {
                        dv.put(D_STATUS, Donation.STATUS_AVAILABLE);
                    }
                    db.update(T_DONATIONS, dv, D_ID + " = ?", new String[]{String.valueOf(d.id)});
                }
            }
            db.delete(T_REQUESTS, R_ID + " = ?", new String[]{String.valueOf(requestId)});
            NotificationDao.insert(db, r.receiverId, "Request removed",
                    "An admin removed your request for \"" + r.donationTitle + "\".");
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    public DonationRequest getById(long id) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                SELECT_JOINED + "WHERE r." + R_ID + " = ?", new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? fromCursor(c) : null;
        }
    }

    public List<DonationRequest> getForReceiver(long receiverId, String statusOrNull) {
        return byColumn("r." + R_RECEIVER_ID, receiverId, statusOrNull);
    }

    /** Requests made on this donor's items. */
    public List<DonationRequest> getForDonor(long donorId, String statusOrNull) {
        return byColumn("r." + R_DONOR_ID, donorId, statusOrNull);
    }

    public List<DonationRequest> getForDonation(long donationId) {
        return byColumn("r." + R_DONATION_ID, donationId, null);
    }

    /** Completed donations given or received by this user. */
    public List<DonationRequest> getHistory(long userId) {
        List<DonationRequest> out = new ArrayList<>();
        String id = String.valueOf(userId);
        try (Cursor c = helper.getReadableDatabase().rawQuery(SELECT_JOINED + "WHERE r."
                        + R_STATUS + " = ? AND (r." + R_DONOR_ID + " = ? OR r." + R_RECEIVER_ID
                        + " = ?) ORDER BY r." + R_UPDATED + " DESC",
                new String[]{DonationRequest.STATUS_COMPLETED, id, id})) {
            while (c.moveToNext()) out.add(fromCursor(c));
        }
        return out;
    }

    public List<DonationRequest> getAll(String statusOrNull) {
        List<DonationRequest> out = new ArrayList<>();
        String sql = SELECT_JOINED + (statusOrNull != null ? "WHERE r." + R_STATUS + " = ? " : "")
                + "ORDER BY r." + R_CREATED + " DESC";
        String[] args = statusOrNull != null ? new String[]{statusOrNull} : new String[0];
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql, args)) {
            while (c.moveToNext()) out.add(fromCursor(c));
        }
        return out;
    }

    /** Platform-wide stats (userId < 0) or stats for one donor/receiver. */
    public ImpactStats getStats(long userId, String role) {
        ImpactStats s = new ImpactStats();
        SQLiteDatabase db = helper.getReadableDatabase();
        String userFilter = "";
        String[] args = new String[0];
        if (userId > 0) {
            userFilter = " AND " + ("RECEIVER".equals(role) ? R_RECEIVER_ID : R_DONOR_ID) + " = ?";
            args = new String[]{String.valueOf(userId)};
        }
        try (Cursor c = db.rawQuery("SELECT COUNT(*), COALESCE(SUM(" + R_QUANTITY + "), 0) FROM "
                + T_REQUESTS + " WHERE " + R_STATUS + " = '" + DonationRequest.STATUS_COMPLETED
                + "'" + userFilter, args)) {
            if (c.moveToFirst()) {
                s.successfulDonations = c.getInt(0);
                s.itemsDonated = c.getInt(1);
            }
        }
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + T_REQUESTS + " WHERE " + R_STATUS
                + " = '" + DonationRequest.STATUS_PENDING + "'" + userFilter, args)) {
            if (c.moveToFirst()) s.pendingRequests = c.getInt(0);
        }
        String listingFilter = "";
        String[] listingArgs = new String[0];
        if (userId > 0 && !"RECEIVER".equals(role)) {
            listingFilter = " AND " + D_DONOR_ID + " = ?";
            listingArgs = new String[]{String.valueOf(userId)};
        }
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + T_DONATIONS + " WHERE " + D_STATUS
                + " != '" + Donation.STATUS_REMOVED + "'" + listingFilter, listingArgs)) {
            if (c.moveToFirst()) s.listings = c.getInt(0);
        }
        return s;
    }

    private List<DonationRequest> byColumn(String column, long value, String statusOrNull) {
        List<DonationRequest> out = new ArrayList<>();
        String sql = SELECT_JOINED + "WHERE " + column + " = ?"
                + (statusOrNull != null ? " AND r." + R_STATUS + " = ?" : "")
                + " ORDER BY CASE r." + R_STATUS + " WHEN 'PENDING' THEN 0 WHEN 'APPROVED' THEN 1 ELSE 2 END, r."
                + R_UPDATED + " DESC";
        String[] args = statusOrNull != null
                ? new String[]{String.valueOf(value), statusOrNull}
                : new String[]{String.valueOf(value)};
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql, args)) {
            while (c.moveToNext()) out.add(fromCursor(c));
        }
        return out;
    }

    private static void setStatus(SQLiteDatabase db, long requestId, String status, long now) {
        ContentValues cv = new ContentValues();
        cv.put(R_STATUS, status);
        cv.put(R_UPDATED, now);
        db.update(T_REQUESTS, cv, R_ID + " = ?", new String[]{String.valueOf(requestId)});
    }

    private static DonationRequest fromCursor(Cursor c) {
        DonationRequest r = new DonationRequest();
        r.id = c.getLong(c.getColumnIndexOrThrow(R_ID));
        r.donationId = c.getLong(c.getColumnIndexOrThrow(R_DONATION_ID));
        r.receiverId = c.getLong(c.getColumnIndexOrThrow(R_RECEIVER_ID));
        r.donorId = c.getLong(c.getColumnIndexOrThrow(R_DONOR_ID));
        r.quantity = c.getInt(c.getColumnIndexOrThrow(R_QUANTITY));
        r.message = c.getString(c.getColumnIndexOrThrow(R_MESSAGE));
        r.status = c.getString(c.getColumnIndexOrThrow(R_STATUS));
        r.createdAt = c.getLong(c.getColumnIndexOrThrow(R_CREATED));
        r.updatedAt = c.getLong(c.getColumnIndexOrThrow(R_UPDATED));
        r.donationTitle = c.getString(c.getColumnIndexOrThrow("d_title"));
        r.donationCategory = c.getString(c.getColumnIndexOrThrow("d_category"));
        r.donationImage = c.getString(c.getColumnIndexOrThrow("d_image"));
        r.receiverName = c.getString(c.getColumnIndexOrThrow("r_name"));
        r.receiverPhone = c.getString(c.getColumnIndexOrThrow("r_phone"));
        r.donorName = c.getString(c.getColumnIndexOrThrow("du_name"));
        r.donorPhone = c.getString(c.getColumnIndexOrThrow("du_phone"));
        return r;
    }
}
