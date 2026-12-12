package com.example.myapplication;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.example.myapplication.data.Db;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.data.NotificationDao;
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.ImpactStats;
import com.example.myapplication.model.User;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Runs against the live online database. Each test uses throwaway accounts with a unique
 * tag and deletes them (with everything they created) afterwards.
 */
@RunWith(AndroidJUnit4.class)
public class DonationFlowTest {

    private UserDao users;
    private DonationDao donations;
    private RequestDao requests;
    private NotificationDao notifications;
    private long donor, receiverA, receiverB;
    private String tag, dinaEmail;

    @Before
    public void setUp() throws SQLException {
        users = new UserDao();
        donations = new DonationDao();
        requests = new RequestDao();
        notifications = new NotificationDao();
        tag = "t" + System.currentTimeMillis();
        dinaEmail = "dina." + tag + "@test.dignityloop";
        donor = users.register("Dina Donor", dinaEmail, "03001112222", "Lahore", "donate123", User.ROLE_DONOR);
        receiverA = users.register("Rami Receiver", "rami." + tag + "@test.dignityloop", "03003334444", "Lahore", "receive123", User.ROLE_RECEIVER);
        receiverB = users.register("Sara Receiver", "sara." + tag + "@test.dignityloop", "03005556666", "Karachi", "receive123", User.ROLE_RECEIVER);
    }

    @After
    public void tearDown() throws SQLException {
        for (long id : new long[]{donor, receiverA, receiverB}) {
            if (id > 0) users.delete(id);
        }
    }

    private List<DonationRequest> forDonor(String status) throws SQLException {
        List<DonationRequest> out = new ArrayList<>();
        for (DonationRequest r : requests.getForDonor(donor)) {
            if (status == null || status.equals(r.status)) out.add(r);
        }
        return out;
    }

    private long createDonation(int qty) throws SQLException {
        Donation d = new Donation();
        d.donorId = donor;
        d.title = "School bag " + tag;
        d.category = "School Bags";
        d.description = "Blue school bag, barely used.";
        d.quantity = qty;
        d.condition = "Like New";
        d.location = "Lahore";
        return donations.insert(d, null);
    }

    @Test
    public void authentication() throws SQLException {
        assertEquals(-1, users.register("Dup", dinaEmail.toUpperCase(), "03001112222", "X", "donate123", User.ROLE_DONOR));
        assertNotNull(users.login(dinaEmail, "donate123").user);
        assertNull(users.login(dinaEmail, "wrong-pass1").user);
        assertNull(users.login("nobody." + tag + "@test.dignityloop", "donate123").user);
        assertNotNull(users.login(Db.DEFAULT_ADMIN_EMAIL, Db.DEFAULT_ADMIN_PASSWORD).user);

        users.setActive(donor, false);
        assertNull(users.login(dinaEmail, "donate123").user);
    }

    @Test
    public void fullRequestLifecycle() throws SQLException {
        long id = createDonation(3);
        assertEquals(1, donations.searchAvailable(tag, "School Bags", 50).size());
        assertEquals(0, donations.searchAvailable("bicycle " + tag, null, 50).size());

        assertNull(requests.create(id, receiverA, 2, "For my two kids"));
        assertNotNull("duplicate open request blocked", requests.create(id, receiverA, 1, ""));
        assertNotNull("donor can't request own item", requests.create(id, donor, 1, ""));
        assertNotNull("can't exceed available", requests.create(id, receiverB, 4, ""));
        assertNull(requests.create(id, receiverB, 2, ""));
        assertEquals(2, notifications.unreadCount(donor));

        DonationRequest a = requests.getForReceiver(receiverA).get(0);
        assertNull(requests.approve(a.id));
        Donation after = donations.getById(id);
        assertEquals(1, after.availableQuantity);
        assertTrue(after.isAvailable());

        // B asked for 2 but only 1 is left, so it is closed automatically.
        DonationRequest b = requests.getForReceiver(receiverB).get(0);
        assertEquals(DonationRequest.STATUS_REJECTED, b.status);

        assertNotNull("rejected request cannot be completed", requests.complete(b.id));
        assertNull(requests.complete(a.id));
        ImpactStats stats = requests.getStats(donor, User.ROLE_DONOR);
        assertEquals(1, stats.successfulDonations);
        assertEquals(2, stats.itemsDonated);
        assertEquals(1, requests.getHistory(donor).size());
        assertEquals(1, requests.getHistory(receiverA).size());

        assertNotNull("history items can't be deleted", donations.delete(id));
    }

    @Test
    public void approvingLastUnitMarksClaimed() throws SQLException {
        long id = createDonation(1);
        assertNull(requests.create(id, receiverA, 1, ""));
        long reqId = forDonor(DonationRequest.STATUS_PENDING).get(0).id;
        assertNull(requests.approve(reqId));
        Donation d = donations.getById(id);
        assertEquals(Donation.STATUS_CLAIMED, d.status);
        assertFalse(d.isAvailable());
        assertTrue(donations.searchAvailable(tag, null, 50).isEmpty());
    }

    @Test
    public void editQuantityRespectsClaimedUnits() throws SQLException {
        long id = createDonation(3);
        requests.create(id, receiverA, 2, "");
        requests.approve(forDonor(null).get(0).id);
        Donation d = donations.getById(id);
        d.quantity = 1;
        assertNotNull(donations.update(d, null));
        d.quantity = 5;
        assertNull(donations.update(d, null));
        assertEquals(3, donations.getById(id).availableQuantity);
    }

    @Test
    public void cancelAndReject() throws SQLException {
        long id = createDonation(2);
        requests.create(id, receiverA, 1, "");
        requests.create(id, receiverB, 1, "");
        List<DonationRequest> pending = forDonor(DonationRequest.STATUS_PENDING);
        assertEquals(2, pending.size());
        DonationRequest a = requests.getForReceiver(receiverA).get(0);
        DonationRequest b = requests.getForReceiver(receiverB).get(0);
        assertNull(requests.cancel(a.id));
        assertNull(requests.reject(b.id));
        assertEquals(2, donations.getById(id).availableQuantity);
        assertNull("cancelled request frees receiver to ask again", requests.create(id, receiverA, 1, ""));
        assertNull(donations.delete(id));
    }

    @Test
    public void reportAndAdminRemoval() throws SQLException {
        long id = createDonation(2);
        requests.create(id, receiverA, 1, "");
        assertTrue(donations.report(id, receiverB, "Looks damaged"));
        assertFalse("one report per user", donations.report(id, receiverB, "Again"));
        assertEquals(1, donations.getAllForAdmin(tag, true).size());

        donations.removeByAdmin(id, "Item is damaged");
        assertEquals(Donation.STATUS_REMOVED, donations.getById(id).status);
        assertTrue(donations.searchAvailable(tag, null, 50).isEmpty());
        assertEquals(DonationRequest.STATUS_REJECTED,
                requests.getForReceiver(receiverA).get(0).status);

        donations.restoreByAdmin(id);
        assertEquals(Donation.STATUS_AVAILABLE, donations.getById(id).status);
        assertEquals(0, donations.getById(id).reportCount);
    }

    @Test
    public void deletingUserCascades() throws SQLException {
        long id = createDonation(1);
        requests.create(id, receiverA, 1, "");
        users.delete(donor);
        donor = -1;
        assertNull(donations.getById(id));
        assertTrue(requests.getForReceiver(receiverA).isEmpty());
    }
}
