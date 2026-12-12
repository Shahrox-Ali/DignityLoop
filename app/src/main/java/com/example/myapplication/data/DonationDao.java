package com.example.myapplication.data;

import static com.example.myapplication.data.DatabaseHelper.*;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.User;

import java.util.ArrayList;
import java.util.List;

public class DonationDao {

    private static final String SELECT_WITH_DONOR =
            "SELECT d.*, u." + U_NAME + " AS donor_name FROM " + T_DONATIONS + " d "
                    + "JOIN " + T_USERS + " u ON u." + U_ID + " = d." + D_DONOR_ID + " ";

    private final DatabaseHelper helper;

    public DonationDao(Context context) {
        helper = DatabaseHelper.getInstance(context);
    }

    public long insert(Donation d) {
        long now = System.currentTimeMillis();
        ContentValues cv = toValues(d);
        cv.put(D_DONOR_ID, d.donorId);
        cv.put(D_AVAILABLE, d.quantity);
        cv.put(D_STATUS, Donation.STATUS_AVAILABLE);
        cv.put(D_REPORTS, 0);
        cv.put(D_CREATED, now);
        cv.put(D_UPDATED, now);
        return helper.getWritableDatabase().insert(T_DONATIONS, null, cv);
    }

    /**
     * Updates a listing. Units already claimed by approved/completed requests stay claimed,
     * so the new quantity cannot go below that number.
     *
     * @return null on success, or an error message.
     */
    public String update(Donation d) {
        Donation current = getById(d.id);
        if (current == null) return "Listing not found";
        if (Donation.STATUS_REMOVED.equals(current.status)) {
            return "This listing was removed by an admin and can't be edited";
        }
        int claimed = current.quantity - current.availableQuantity;
        if (d.quantity < claimed) {
            return claimed + " unit(s) are already promised to receivers; quantity can't be lower";
        }
        int available = d.quantity - claimed;
        ContentValues cv = toValues(d);
        cv.put(D_AVAILABLE, available);
        cv.put(D_STATUS, available > 0 ? Donation.STATUS_AVAILABLE : Donation.STATUS_CLAIMED);
        cv.put(D_UPDATED, System.currentTimeMillis());
        helper.getWritableDatabase().update(T_DONATIONS, cv, D_ID + " = ?",
                new String[]{String.valueOf(d.id)});
        return null;
    }

    /**
     * Deletes a donor's listing. Listings with approved or completed requests are kept so the
     * donation history stays intact. Receivers with pending requests are notified.
     *
     * @return null on success, or an error message.
     */
    public String delete(long donationId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        Donation d = getById(donationId);
        if (d == null) return "Listing not found";
        try (Cursor c = db.rawQuery("SELECT COUNT(*) FROM " + T_REQUESTS + " WHERE "
                        + R_DONATION_ID + " = ? AND " + R_STATUS + " IN (?, ?)",
                new String[]{String.valueOf(donationId), DonationRequest.STATUS_APPROVED,
                        DonationRequest.STATUS_COMPLETED})) {
            if (c.moveToFirst() && c.getInt(0) > 0) {
                return "This item has approved or completed requests, so it's part of your "
                        + "donation history and can't be deleted. Edit the quantity instead.";
            }
        }
        db.beginTransaction();
        try {
            notifyPendingReceivers(db, donationId, "Request closed",
                    "The donor withdrew \"" + d.title + "\", so your request was closed.");
            db.delete(T_DONATIONS, D_ID + " = ?", new String[]{String.valueOf(donationId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
        return null;
    }

    public Donation getById(long id) {
        try (Cursor c = helper.getReadableDatabase().rawQuery(
                SELECT_WITH_DONOR + "WHERE d." + D_ID + " = ?", new String[]{String.valueOf(id)})) {
            return c.moveToFirst() ? fromCursor(c) : null;
        }
    }

    /** Available listings for receivers, filtered by optional search text and category. */
    public List<Donation> searchAvailable(String query, String category) {
        StringBuilder where = new StringBuilder("WHERE d." + D_STATUS + " = ? AND d."
                + D_AVAILABLE + " > 0 AND u." + U_ACTIVE + " = 1");
        List<String> args = new ArrayList<>();
        args.add(Donation.STATUS_AVAILABLE);
        appendFilters(where, args, query, category);
        return list(SELECT_WITH_DONOR + where + " ORDER BY d." + D_CREATED + " DESC", args);
    }

    public List<Donation> getByDonor(long donorId) {
        List<String> args = new ArrayList<>();
        args.add(String.valueOf(donorId));
        return list(SELECT_WITH_DONOR + "WHERE d." + D_DONOR_ID + " = ? ORDER BY d."
                + D_CREATED + " DESC", args);
    }

    /** Admin view: all listings, optionally only reported ones. */
    public List<Donation> getAllForAdmin(String query, boolean reportedOnly) {
        StringBuilder where = new StringBuilder("WHERE 1 = 1");
        List<String> args = new ArrayList<>();
        if (reportedOnly) {
            where.append(" AND d.").append(D_REPORTS).append(" > 0 AND d.").append(D_STATUS)
                    .append(" != ?");
            args.add(Donation.STATUS_REMOVED);
        }
        appendFilters(where, args, query, null);
        String order = reportedOnly ? "d." + D_REPORTS + " DESC, " : "";
        return list(SELECT_WITH_DONOR + where + " ORDER BY " + order + "d." + D_CREATED
                + " DESC", args);
    }

    /**
     * Records a report from a user. Each user can report a listing once.
     *
     * @return false if this user already reported it.
     */
    public boolean report(long donationId, long userId, String reason) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put(RP_DONATION_ID, donationId);
            cv.put(RP_USER_ID, userId);
            cv.put(RP_REASON, reason);
            cv.put(RP_CREATED, System.currentTimeMillis());
            if (db.insertWithOnConflict(T_REPORTS, null, cv, SQLiteDatabase.CONFLICT_IGNORE) == -1) {
                return false;
            }
            db.execSQL("UPDATE " + T_DONATIONS + " SET " + D_REPORTS + " = " + D_REPORTS
                    + " + 1 WHERE " + D_ID + " = ?", new Object[]{donationId});
            Donation d = getById(donationId);
            try (Cursor c = db.rawQuery("SELECT " + U_ID + " FROM " + T_USERS + " WHERE "
                    + U_ROLE + " = ?", new String[]{User.ROLE_ADMIN})) {
                while (c.moveToNext()) {
                    NotificationDao.insert(db, c.getLong(0), "Listing reported",
                            "\"" + (d != null ? d.title : "A listing") + "\" was reported: "
                                    + reason);
                }
            }
            db.setTransactionSuccessful();
            return true;
        } finally {
            db.endTransaction();
        }
    }

    public List<String> getReportReasons(long donationId) {
        List<String> reasons = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().query(T_REPORTS, new String[]{RP_REASON},
                RP_DONATION_ID + " = ?", new String[]{String.valueOf(donationId)},
                null, null, RP_CREATED + " DESC")) {
            while (c.moveToNext()) reasons.add(c.getString(0));
        }
        return reasons;
    }

    /** Admin keeps the listing: clears its reports. */
    public void dismissReports(long donationId) {
        SQLiteDatabase db = helper.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete(T_REPORTS, RP_DONATION_ID + " = ?", new String[]{String.valueOf(donationId)});
            ContentValues cv = new ContentValues();
            cv.put(D_REPORTS, 0);
            db.update(T_DONATIONS, cv, D_ID + " = ?", new String[]{String.valueOf(donationId)});
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Admin removes an inappropriate listing: hides it, closes pending requests, tells the donor. */
    public void removeByAdmin(long donationId, String reason) {
        SQLiteDatabase db = helper.getWritableDatabase();
        Donation d = getById(donationId);
        if (d == null) return;
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put(D_STATUS, Donation.STATUS_REMOVED);
            cv.put(D_UPDATED, System.currentTimeMillis());
            db.update(T_DONATIONS, cv, D_ID + " = ?", new String[]{String.valueOf(donationId)});
            notifyPendingReceivers(db, donationId, "Request closed",
                    "\"" + d.title + "\" is no longer available, so your request was closed.");
            ContentValues rv = new ContentValues();
            rv.put(R_STATUS, DonationRequest.STATUS_REJECTED);
            rv.put(R_UPDATED, System.currentTimeMillis());
            db.update(T_REQUESTS, rv, R_DONATION_ID + " = ? AND " + R_STATUS + " = ?",
                    new String[]{String.valueOf(donationId), DonationRequest.STATUS_PENDING});
            NotificationDao.insert(db, d.donorId, "Listing removed",
                    "An admin removed \"" + d.title + "\". Reason: " + reason);
            db.setTransactionSuccessful();
        } finally {
            db.endTransaction();
        }
    }

    /** Admin restores a removed listing. */
    public void restoreByAdmin(long donationId) {
        Donation d = getById(donationId);
        if (d == null) return;
        ContentValues cv = new ContentValues();
        cv.put(D_STATUS, d.availableQuantity > 0 ? Donation.STATUS_AVAILABLE : Donation.STATUS_CLAIMED);
        cv.put(D_REPORTS, 0);
        cv.put(D_UPDATED, System.currentTimeMillis());
        SQLiteDatabase db = helper.getWritableDatabase();
        db.delete(T_REPORTS, RP_DONATION_ID + " = ?", new String[]{String.valueOf(donationId)});
        db.update(T_DONATIONS, cv, D_ID + " = ?", new String[]{String.valueOf(donationId)});
        NotificationDao.insert(db, d.donorId, "Listing restored",
                "An admin restored \"" + d.title + "\".");
    }

    private void notifyPendingReceivers(SQLiteDatabase db, long donationId, String title,
                                        String message) {
        try (Cursor c = db.query(T_REQUESTS, new String[]{R_RECEIVER_ID},
                R_DONATION_ID + " = ? AND " + R_STATUS + " = ?",
                new String[]{String.valueOf(donationId), DonationRequest.STATUS_PENDING},
                null, null, null)) {
            while (c.moveToNext()) {
                NotificationDao.insert(db, c.getLong(0), title, message);
            }
        }
    }

    private static void appendFilters(StringBuilder where, List<String> args, String query,
                                      String category) {
        if (query != null && !query.trim().isEmpty()) {
            where.append(" AND (d.").append(D_TITLE).append(" LIKE ? OR d.")
                    .append(D_DESCRIPTION).append(" LIKE ? OR d.").append(D_LOCATION)
                    .append(" LIKE ?)");
            String like = "%" + query.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        if (category != null && !category.isEmpty()) {
            where.append(" AND d.").append(D_CATEGORY).append(" = ?");
            args.add(category);
        }
    }

    private List<Donation> list(String sql, List<String> args) {
        List<Donation> out = new ArrayList<>();
        try (Cursor c = helper.getReadableDatabase().rawQuery(sql, args.toArray(new String[0]))) {
            while (c.moveToNext()) out.add(fromCursor(c));
        }
        return out;
    }

    private static ContentValues toValues(Donation d) {
        ContentValues cv = new ContentValues();
        cv.put(D_TITLE, d.title.trim());
        cv.put(D_CATEGORY, d.category);
        cv.put(D_DESCRIPTION, d.description.trim());
        cv.put(D_QUANTITY, d.quantity);
        cv.put(D_CONDITION, d.condition);
        cv.put(D_IMAGE, d.imagePath);
        cv.put(D_LOCATION, d.location == null ? "" : d.location.trim());
        return cv;
    }

    private static Donation fromCursor(Cursor c) {
        Donation d = new Donation();
        d.id = c.getLong(c.getColumnIndexOrThrow(D_ID));
        d.donorId = c.getLong(c.getColumnIndexOrThrow(D_DONOR_ID));
        d.donorName = c.getString(c.getColumnIndexOrThrow("donor_name"));
        d.title = c.getString(c.getColumnIndexOrThrow(D_TITLE));
        d.category = c.getString(c.getColumnIndexOrThrow(D_CATEGORY));
        d.description = c.getString(c.getColumnIndexOrThrow(D_DESCRIPTION));
        d.quantity = c.getInt(c.getColumnIndexOrThrow(D_QUANTITY));
        d.availableQuantity = c.getInt(c.getColumnIndexOrThrow(D_AVAILABLE));
        d.condition = c.getString(c.getColumnIndexOrThrow(D_CONDITION));
        d.imagePath = c.getString(c.getColumnIndexOrThrow(D_IMAGE));
        d.location = c.getString(c.getColumnIndexOrThrow(D_LOCATION));
        d.status = c.getString(c.getColumnIndexOrThrow(D_STATUS));
        d.reportCount = c.getInt(c.getColumnIndexOrThrow(D_REPORTS));
        d.createdAt = c.getLong(c.getColumnIndexOrThrow(D_CREATED));
        d.updatedAt = c.getLong(c.getColumnIndexOrThrow(D_UPDATED));
        return d;
    }
}
