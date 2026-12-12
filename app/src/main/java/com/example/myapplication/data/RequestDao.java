package com.example.myapplication.data;

import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.ImpactStats;
import com.example.myapplication.model.User;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Request lifecycle: PENDING -> APPROVED -> COMPLETED, or PENDING -> REJECTED / CANCELLED.
 * Approving reserves units from the listing. Rows are locked (SELECT ... FOR UPDATE) so two
 * people acting at the same time on different phones can't over-claim an item.
 */
public class RequestDao {

    private static final String SELECT_JOINED =
            "SELECT r.*, d.title AS d_title, d.category AS d_category, d.has_image AS d_has_image, "
                    + "d.updated_at AS d_updated, ru.name AS r_name, ru.phone AS r_phone, "
                    + "du.name AS du_name, du.phone AS du_phone "
                    + "FROM requests r "
                    + "JOIN donations d ON d.id = r.donation_id "
                    + "JOIN users ru ON ru.id = r.receiver_id "
                    + "JOIN users du ON du.id = r.donor_id ";

    /** @return null on success, or an error message. */
    public String create(long donationId, long receiverId, int quantity, String message) throws SQLException {
        return Db.tx(c -> {
            Donation d = DonationDao.getById(c, donationId, true);
            if (d == null) return "This item no longer exists";
            if (!d.isAvailable()) return "This item is no longer available";
            if (d.donorId == receiverId) return "You can't request your own donation";
            if (quantity < 1) return "Request at least 1 item";
            if (quantity > d.availableQuantity) return "Only " + d.availableQuantity + " available";
            if (Db.count(c, "SELECT COUNT(*) FROM requests WHERE donation_id = ? AND receiver_id = ? "
                    + "AND status IN (?, ?)", donationId, receiverId, DonationRequest.STATUS_PENDING,
                    DonationRequest.STATUS_APPROVED) > 0) {
                return "You already have an open request for this item";
            }
            long now = System.currentTimeMillis();
            Db.insert(c, "INSERT INTO requests (donation_id, receiver_id, donor_id, quantity, message, status, "
                            + "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    donationId, receiverId, d.donorId, quantity, message == null ? "" : message.trim(),
                    DonationRequest.STATUS_PENDING, now, now);
            NotificationDao.insert(c, d.donorId, "New request",
                    "Someone requested " + quantity + " × \"" + d.title + "\". Review it in My Donations.");
            return null;
        });
    }

    /** A pending or approved request by this receiver for this donation, if any. */
    public DonationRequest getActiveRequestFor(long donationId, long receiverId) throws SQLException {
        List<DonationRequest> list = query(SELECT_JOINED + "WHERE r.donation_id = ? AND r.receiver_id = ? "
                        + "AND r.status IN (?, ?) LIMIT 1", donationId, receiverId,
                DonationRequest.STATUS_PENDING, DonationRequest.STATUS_APPROVED);
        return list.isEmpty() ? null : list.get(0);
    }

    /** @return null on success, or an error message. */
    public String approve(long requestId) throws SQLException {
        return Db.tx(c -> {
            DonationRequest r = getById(c, requestId, true);
            if (r == null) return "Request not found";
            if (!DonationRequest.STATUS_PENDING.equals(r.status)) return "Request is no longer pending";
            Donation d = DonationDao.getById(c, r.donationId, true);
            if (d == null || Donation.STATUS_REMOVED.equals(d.status)) return "Listing is no longer active";
            if (r.quantity > d.availableQuantity) {
                return "Only " + d.availableQuantity + " left; this request asks for " + r.quantity;
            }
            int remaining = d.availableQuantity - r.quantity;
            long now = System.currentTimeMillis();
            Db.update(c, "UPDATE donations SET available_quantity = ?, status = ?, updated_at = ? WHERE id = ?",
                    remaining, remaining > 0 ? Donation.STATUS_AVAILABLE : Donation.STATUS_CLAIMED, now, d.id);
            setStatus(c, requestId, DonationRequest.STATUS_APPROVED, now);
            NotificationDao.insert(c, r.receiverId, "Request approved",
                    "Your request for \"" + d.title + "\" was approved. Contact the donor"
                            + (r.donorPhone != null && !r.donorPhone.isEmpty() ? " at " + r.donorPhone : "")
                            + " to arrange pickup.");

            // Close other pending requests that can no longer be fulfilled.
            List<long[]> others = new ArrayList<>();
            try (PreparedStatement ps = c.prepareStatement("SELECT id, receiver_id, quantity FROM requests "
                    + "WHERE donation_id = ? AND status = ?")) {
                ps.setLong(1, d.id);
                ps.setString(2, DonationRequest.STATUS_PENDING);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) others.add(new long[]{rs.getLong(1), rs.getLong(2), rs.getLong(3)});
                }
            }
            for (long[] o : others) {
                if (o[2] > remaining) {
                    setStatus(c, o[0], DonationRequest.STATUS_REJECTED, now);
                    NotificationDao.insert(c, o[1], "Request closed",
                            "\"" + d.title + "\" was claimed by someone else.");
                }
            }
            return null;
        });
    }

    public String reject(long requestId) throws SQLException {
        return transition(requestId, DonationRequest.STATUS_PENDING, DonationRequest.STATUS_REJECTED,
                "Request is no longer pending", (c, r) -> NotificationDao.insert(c, r.receiverId,
                        "Request declined", "Your request for \"" + r.donationTitle + "\" was declined by the donor."));
    }

    /** Receiver withdraws a pending request. */
    public String cancel(long requestId) throws SQLException {
        return transition(requestId, DonationRequest.STATUS_PENDING, DonationRequest.STATUS_CANCELLED,
                "Only pending requests can be cancelled", (c, r) -> NotificationDao.insert(c, r.donorId,
                        "Request cancelled", r.receiverName + " cancelled their request for \"" + r.donationTitle + "\"."));
    }

    /** Donor confirms the approved item was handed over. */
    public String complete(long requestId) throws SQLException {
        return transition(requestId, DonationRequest.STATUS_APPROVED, DonationRequest.STATUS_COMPLETED,
                "Only approved requests can be completed", (c, r) -> NotificationDao.insert(c, r.receiverId,
                        "Donation completed", "\"" + r.donationTitle
                                + "\" was marked as handed over. Thank you for being part of DignityLoop!"));
    }

    private interface AfterChange {
        void run(Connection c, DonationRequest r) throws SQLException;
    }

    private String transition(long requestId, String from, String to, String wrongState, AfterChange after)
            throws SQLException {
        return Db.tx(c -> {
            DonationRequest r = getById(c, requestId, true);
            if (r == null) return "Request not found";
            if (!from.equals(r.status)) return wrongState;
            setStatus(c, requestId, to, System.currentTimeMillis());
            after.run(c, r);
            return null;
        });
    }

    /** Admin deletes a request. If it was approved, its units go back to the listing. */
    public void deleteByAdmin(long requestId) throws SQLException {
        Db.tx(c -> {
            DonationRequest r = getById(c, requestId, true);
            if (r == null) return null;
            if (DonationRequest.STATUS_APPROVED.equals(r.status)) {
                Donation d = DonationDao.getById(c, r.donationId, true);
                if (d != null) {
                    String status = Donation.STATUS_REMOVED.equals(d.status) ? d.status : Donation.STATUS_AVAILABLE;
                    Db.update(c, "UPDATE donations SET available_quantity = ?, status = ? WHERE id = ?",
                            d.availableQuantity + r.quantity, status, d.id);
                }
            }
            Db.update(c, "DELETE FROM requests WHERE id = ?", requestId);
            NotificationDao.insert(c, r.receiverId, "Request removed",
                    "An admin removed your request for \"" + r.donationTitle + "\".");
            return null;
        });
    }

    public List<DonationRequest> getForReceiver(long receiverId) throws SQLException {
        return query(SELECT_JOINED + "WHERE r.receiver_id = ?" + ORDER_ACTIVE_FIRST, receiverId);
    }

    /** Requests made on this donor's items. */
    public List<DonationRequest> getForDonor(long donorId) throws SQLException {
        return query(SELECT_JOINED + "WHERE r.donor_id = ?" + ORDER_ACTIVE_FIRST, donorId);
    }

    public List<DonationRequest> getForDonation(long donationId) throws SQLException {
        return query(SELECT_JOINED + "WHERE r.donation_id = ?" + ORDER_ACTIVE_FIRST, donationId);
    }

    /** Completed donations given or received by this user. */
    public List<DonationRequest> getHistory(long userId) throws SQLException {
        return query(SELECT_JOINED + "WHERE r.status = ? AND (r.donor_id = ? OR r.receiver_id = ?) "
                + "ORDER BY r.updated_at DESC", DonationRequest.STATUS_COMPLETED, userId, userId);
    }

    public List<DonationRequest> getAll(String statusOrNull) throws SQLException {
        if (statusOrNull == null) {
            return query(SELECT_JOINED + "ORDER BY r.created_at DESC LIMIT 500");
        }
        return query(SELECT_JOINED + "WHERE r.status = ? ORDER BY r.created_at DESC LIMIT 500", statusOrNull);
    }

    /** Platform-wide stats (userId &lt;= 0) or stats for one donor/receiver. */
    public ImpactStats getStats(long userId, String role) throws SQLException {
        return Db.query(c -> {
            ImpactStats s = new ImpactStats();
            boolean mine = userId > 0;
            String col = User.ROLE_RECEIVER.equals(role) ? "receiver_id" : "donor_id";
            String filter = mine ? " AND " + col + " = " + userId : "";
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*), COALESCE(SUM(quantity), 0) "
                    + "FROM requests WHERE status = ?" + filter)) {
                ps.setString(1, DonationRequest.STATUS_COMPLETED);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        s.successfulDonations = rs.getInt(1);
                        s.itemsDonated = rs.getInt(2);
                    }
                }
            }
            s.pendingRequests = (int) Db.count(c, "SELECT COUNT(*) FROM requests WHERE status = ?" + filter,
                    DonationRequest.STATUS_PENDING);
            String listingFilter = mine && !User.ROLE_RECEIVER.equals(role) ? " AND donor_id = " + userId : "";
            s.listings = (int) Db.count(c, "SELECT COUNT(*) FROM donations WHERE status != ?" + listingFilter,
                    Donation.STATUS_REMOVED);
            return s;
        });
    }

    private static final String ORDER_ACTIVE_FIRST =
            " ORDER BY CASE r.status WHEN 'PENDING' THEN 0 WHEN 'APPROVED' THEN 1 ELSE 2 END, r.updated_at DESC";

    private static DonationRequest getById(Connection c, long id, boolean forUpdate) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(SELECT_JOINED + "WHERE r.id = ?"
                + (forUpdate ? " FOR UPDATE" : ""))) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? fromRow(rs) : null;
            }
        }
    }

    private static List<DonationRequest> query(String sql, Object... args) throws SQLException {
        return Db.query(c -> {
            try (PreparedStatement ps = c.prepareStatement(sql)) {
                Db.bind(ps, args);
                List<DonationRequest> out = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) out.add(fromRow(rs));
                }
                return out;
            }
        });
    }

    private static void setStatus(Connection c, long requestId, String status, long now) throws SQLException {
        Db.update(c, "UPDATE requests SET status = ?, updated_at = ? WHERE id = ?", status, now, requestId);
    }

    private static DonationRequest fromRow(ResultSet rs) throws SQLException {
        DonationRequest r = new DonationRequest();
        r.id = rs.getLong("id");
        r.donationId = rs.getLong("donation_id");
        r.receiverId = rs.getLong("receiver_id");
        r.donorId = rs.getLong("donor_id");
        r.quantity = rs.getInt("quantity");
        r.message = rs.getString("message");
        r.status = rs.getString("status");
        r.createdAt = rs.getLong("created_at");
        r.updatedAt = rs.getLong("updated_at");
        r.donationTitle = rs.getString("d_title");
        r.donationCategory = rs.getString("d_category");
        r.donationHasImage = rs.getInt("d_has_image") == 1;
        r.donationUpdatedAt = rs.getLong("d_updated");
        r.receiverName = rs.getString("r_name");
        r.receiverPhone = rs.getString("r_phone");
        r.donorName = rs.getString("du_name");
        r.donorPhone = rs.getString("du_phone");
        return r;
    }
}
