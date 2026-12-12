package com.example.myapplication.data;

import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/** Donation listings and their photos in the online database. Call through Async. */
public class DonationDao {

    private static final String SELECT_WITH_DONOR =
            "SELECT d.*, u.name AS donor_name FROM donations d JOIN users u ON u.id = d.donor_id ";

    /** A photo ready to upload: small thumbnail for lists, full size for the detail screen. */
    public static class Photo {
        public final byte[] thumb;
        public final byte[] full;

        public Photo(byte[] thumb, byte[] full) {
            this.thumb = thumb;
            this.full = full;
        }
    }

    public long insert(Donation d, Photo photo) throws SQLException {
        long now = System.currentTimeMillis();
        return Db.tx(c -> {
            long id = Db.insert(c, "INSERT INTO donations (donor_id, title, category, description, quantity, "
                            + "available_quantity, item_condition, has_image, location, status, report_count, "
                            + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?)",
                    d.donorId, d.title.trim(), d.category, d.description.trim(), d.quantity, d.quantity,
                    d.condition, photo != null ? 1 : 0, loc(d), Donation.STATUS_AVAILABLE, now, now);
            if (photo != null) savePhoto(c, id, photo, now);
            return id;
        });
    }

    /**
     * Updates a listing. Units already promised through approved/completed requests stay claimed.
     *
     * @param photo new photo, or null to keep the current one
     * @return null on success, or an error message
     */
    public String update(Donation d, Photo photo) throws SQLException {
        return Db.tx(c -> {
            Donation current = getById(c, d.id, true);
            if (current == null) return "Listing not found";
            if (Donation.STATUS_REMOVED.equals(current.status)) {
                return "This listing was removed by an admin and can't be edited";
            }
            int claimed = current.quantity - current.availableQuantity;
            if (d.quantity < claimed) {
                return claimed + " unit(s) are already promised to receivers; quantity can't be lower";
            }
            int available = d.quantity - claimed;
            long now = System.currentTimeMillis();
            Db.update(c, "UPDATE donations SET title = ?, category = ?, description = ?, quantity = ?, "
                            + "available_quantity = ?, item_condition = ?, location = ?, status = ?, "
                            + "has_image = ?, updated_at = ? WHERE id = ?",
                    d.title.trim(), d.category, d.description.trim(), d.quantity, available, d.condition,
                    loc(d), available > 0 ? Donation.STATUS_AVAILABLE : Donation.STATUS_CLAIMED,
                    (photo != null || current.hasImage) ? 1 : 0, now, d.id);
            if (photo != null) savePhoto(c, d.id, photo, now);
            return null;
        });
    }

    /**
     * Deletes a listing unless it is part of someone's donation history.
     *
     * @return null on success, or an error message
     */
    public String delete(long donationId) throws SQLException {
        return Db.tx(c -> {
            Donation d = getById(c, donationId, true);
            if (d == null) return "Listing not found";
            if (Db.count(c, "SELECT COUNT(*) FROM requests WHERE donation_id = ? AND status IN (?, ?)",
                    donationId, DonationRequest.STATUS_APPROVED, DonationRequest.STATUS_COMPLETED) > 0) {
                return "This item has approved or completed requests, so it's part of your donation "
                        + "history and can't be deleted. Edit the quantity instead.";
            }
            notifyPendingReceivers(c, donationId, "Request closed",
                    "The donor withdrew \"" + d.title + "\", so your request was closed.");
            Db.update(c, "DELETE FROM requests WHERE donation_id = ?", donationId);
            Db.update(c, "DELETE FROM reports WHERE donation_id = ?", donationId);
            Db.update(c, "DELETE FROM donation_images WHERE donation_id = ?", donationId);
            Db.update(c, "DELETE FROM donations WHERE id = ?", donationId);
            return null;
        });
    }

    public Donation getById(long id) throws SQLException {
        return Db.query(c -> getById(c, id, false));
    }

    static Donation getById(Connection c, long id, boolean forUpdate) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_WITH_DONOR + "WHERE d.id = ?"
                + (forUpdate ? " FOR UPDATE" : ""))) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? fromRow(rs) : null;
            }
        }
    }

    /** Available listings for receivers, filtered by optional search text and category. */
    public List<Donation> searchAvailable(String query, String category, int limit) throws SQLException {
        StringBuilder where = new StringBuilder("WHERE d.status = ? AND d.available_quantity > 0 AND u.is_active = 1");
        List<Object> args = new ArrayList<>();
        args.add(Donation.STATUS_AVAILABLE);
        appendFilters(where, args, query, category);
        return list(SELECT_WITH_DONOR + where + " ORDER BY d.created_at DESC LIMIT " + limit, args);
    }

    public List<Donation> getByDonor(long donorId) throws SQLException {
        List<Object> args = new ArrayList<>();
        args.add(donorId);
        return list(SELECT_WITH_DONOR + "WHERE d.donor_id = ? ORDER BY d.created_at DESC", args);
    }

    /** Admin view: all listings, optionally only reported ones. */
    public List<Donation> getAllForAdmin(String query, boolean reportedOnly) throws SQLException {
        StringBuilder where = new StringBuilder("WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (reportedOnly) {
            where.append(" AND d.report_count > 0 AND d.status != ?");
            args.add(Donation.STATUS_REMOVED);
        }
        appendFilters(where, args, query, null);
        String order = reportedOnly ? "d.report_count DESC, " : "";
        return list(SELECT_WITH_DONOR + where + " ORDER BY " + order + "d.created_at DESC LIMIT 500", args);
    }

    public int countReported() throws SQLException {
        return Db.query(c -> (int) Db.count(c,
                "SELECT COUNT(*) FROM donations WHERE report_count > 0 AND status != ?", Donation.STATUS_REMOVED));
    }

    /** @return the photo bytes (thumbnail or full size), or null. */
    public byte[] getPhoto(long donationId, boolean thumb) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + (thumb ? "thumb" : "full_image")
                    + " FROM donation_images WHERE donation_id = ?")) {
                ps.setLong(1, donationId);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? rs.getBytes(1) : null;
                }
            }
        });
    }

    /**
     * Records a report. Each user can report a listing once.
     *
     * @return false if this user already reported it
     */
    public boolean report(long donationId, long userId, String reason) throws SQLException {
        return Db.tx(c -> {
            if (Db.count(c, "SELECT COUNT(*) FROM reports WHERE donation_id = ? AND user_id = ?",
                    donationId, userId) > 0) {
                return false;
            }
            Db.update(c, "INSERT INTO reports (donation_id, user_id, reason, created_at) VALUES (?, ?, ?, ?)",
                    donationId, userId, reason, System.currentTimeMillis());
            Db.update(c, "UPDATE donations SET report_count = report_count + 1 WHERE id = ?", donationId);
            Donation d = getById(c, donationId, false);
            try (PreparedStatement ps = c.prepareStatement("SELECT id FROM users WHERE role = ?")) {
                ps.setString(1, User.ROLE_ADMIN);
                try (ResultSet rs = ps.executeQuery()) {
                    List<Long> admins = new ArrayList<>();
                    while (rs.next()) admins.add(rs.getLong(1));
                    for (long admin : admins) {
                        NotificationDao.insert(c, admin, "Listing reported",
                                "\"" + (d != null ? d.title : "A listing") + "\" was reported: " + reason);
                    }
                }
            }
            return true;
        });
    }

    public List<String> getReportReasons(long donationId) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT reason FROM reports WHERE donation_id = ? ORDER BY created_at DESC")) {
                ps.setLong(1, donationId);
                List<String> reasons = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) reasons.add(rs.getString(1));
                }
                return reasons;
            }
        });
    }

    /** Admin keeps the listing: clears its reports. */
    public void dismissReports(long donationId) throws SQLException {
        Db.tx(c -> {
            Db.update(c, "DELETE FROM reports WHERE donation_id = ?", donationId);
            return Db.update(c, "UPDATE donations SET report_count = 0 WHERE id = ?", donationId);
        });
    }

    /** Admin removes an inappropriate listing: hides it, closes pending requests, tells the donor. */
    public void removeByAdmin(long donationId, String reason) throws SQLException {
        Db.tx(c -> {
            Donation d = getById(c, donationId, true);
            if (d == null) return null;
            long now = System.currentTimeMillis();
            Db.update(c, "UPDATE donations SET status = ?, updated_at = ? WHERE id = ?",
                    Donation.STATUS_REMOVED, now, donationId);
            notifyPendingReceivers(c, donationId, "Request closed",
                    "\"" + d.title + "\" is no longer available, so your request was closed.");
            Db.update(c, "UPDATE requests SET status = ?, updated_at = ? WHERE donation_id = ? AND status = ?",
                    DonationRequest.STATUS_REJECTED, now, donationId, DonationRequest.STATUS_PENDING);
            NotificationDao.insert(c, d.donorId, "Listing removed",
                    "An admin removed \"" + d.title + "\". Reason: " + reason);
            return null;
        });
    }

    /** Admin restores a removed listing. */
    public void restoreByAdmin(long donationId) throws SQLException {
        Db.tx(c -> {
            Donation d = getById(c, donationId, true);
            if (d == null) return null;
            Db.update(c, "DELETE FROM reports WHERE donation_id = ?", donationId);
            Db.update(c, "UPDATE donations SET status = ?, report_count = 0, updated_at = ? WHERE id = ?",
                    d.availableQuantity > 0 ? Donation.STATUS_AVAILABLE : Donation.STATUS_CLAIMED,
                    System.currentTimeMillis(), donationId);
            NotificationDao.insert(c, d.donorId, "Listing restored",
                    "An admin restored \"" + d.title + "\".");
            return null;
        });
    }

    private static void savePhoto(Connection c, long donationId, Photo photo, long now) throws SQLException {
        Db.update(c, "REPLACE INTO donation_images (donation_id, thumb, full_image, updated_at) VALUES (?, ?, ?, ?)",
                donationId, photo.thumb, photo.full, now);
    }

    static void notifyPendingReceivers(Connection c, long donationId, String title, String message)
            throws SQLException {
        List<Long> receivers = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT receiver_id FROM requests WHERE donation_id = ? AND status = ?")) {
            ps.setLong(1, donationId);
            ps.setString(2, DonationRequest.STATUS_PENDING);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) receivers.add(rs.getLong(1));
            }
        }
        for (long r : receivers) NotificationDao.insert(c, r, title, message);
    }

    private static void appendFilters(StringBuilder where, List<Object> args, String query, String category) {
        if (query != null && !query.trim().isEmpty()) {
            where.append(" AND (LOWER(d.title) LIKE ? OR LOWER(d.description) LIKE ? OR LOWER(d.location) LIKE ?)");
            String like = "%" + query.trim().toLowerCase() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        if (category != null && !category.isEmpty()) {
            where.append(" AND d.category = ?");
            args.add(category);
        }
    }

    private List<Donation> list(String sql, List<Object> args) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                Db.bind(ps, args.toArray());
                List<Donation> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(fromRow(rs));
                }
                return out;
            }
        });
    }

    private static String loc(Donation d) {
        return d.location == null ? "" : d.location.trim();
    }

    static Donation fromRow(ResultSet rs) throws SQLException {
        Donation d = new Donation();
        d.id = rs.getLong("id");
        d.donorId = rs.getLong("donor_id");
        d.donorName = rs.getString("donor_name");
        d.title = rs.getString("title");
        d.category = rs.getString("category");
        d.description = rs.getString("description");
        d.quantity = rs.getInt("quantity");
        d.availableQuantity = rs.getInt("available_quantity");
        d.condition = rs.getString("item_condition");
        d.hasImage = rs.getInt("has_image") == 1;
        d.location = rs.getString("location");
        d.status = rs.getString("status");
        d.reportCount = rs.getInt("report_count");
        d.createdAt = rs.getLong("created_at");
        d.updatedAt = rs.getLong("updated_at");
        return d;
    }
}
