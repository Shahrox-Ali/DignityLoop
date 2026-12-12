package com.example.myapplication;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;

import com.example.myapplication.data.DatabaseHelper;
import com.example.myapplication.data.DonationDao;
import com.example.myapplication.data.NotificationDao;
import com.example.myapplication.data.RequestDao;
import com.example.myapplication.data.UserDao;
import com.example.myapplication.model.Donation;
import com.example.myapplication.model.DonationRequest;
import com.example.myapplication.model.ImpactStats;
import com.example.myapplication.model.User;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.List;

@RunWith(AndroidJUnit4.class)
public class DonationFlowTest {

    private UserDao users;
    private DonationDao donations;
    private RequestDao requests;
    private NotificationDao notifications;
    private long donor, receiverA, receiverB;

    @Before
    public void setUp() {
        Context ctx = InstrumentationRegistry.getInstrumentation().getTargetContext();
        DatabaseHelper.useFreshDatabaseForTests(ctx, "dignityloop_test.db");
        users = new UserDao(ctx);
        donations = new DonationDao(ctx);
        requests = new RequestDao(ctx);
        notifications = new NotificationDao(ctx);
        donor = users.register("Dina Donor", "dina@test.com", "03001112222", "Lahore", "donate123", User.ROLE_DONOR);
        receiverA = users.register("Rami Receiver", "rami@test.com", "03003334444", "Lahore", "receive123", User.ROLE_RECEIVER);
        receiverB = users.register("Sara Receiver", "sara@test.com", "03005556666", "Karachi", "receive123", User.ROLE_RECEIVER);
    }

    private long createDonation(int qty) {
        Donation d = new Donation();
        d.donorId = donor;
        d.title = "School bag";
        d.category = "School Bags";
        d.description = "Blue school bag, barely used.";
        d.quantity = qty;
        d.condition = "Like New";
        d.location = "Lahore";
        return donations.insert(d);
    }

    @Test
    public void authentication() {
        assertEquals(-1, users.register("Dup", "DINA@test.com", "03001112222", "X", "donate123", User.ROLE_DONOR));
        assertNotNull(users.login("dina@test.com", "donate123").user);
        assertNull(users.login("dina@test.com", "wrong-pass1").user);
        assertNull(users.login("nobody@test.com", "donate123").user);
        assertNotNull(users.login(DatabaseHelper.DEFAULT_ADMIN_EMAIL, DatabaseHelper.DEFAULT_ADMIN_PASSWORD).user);

        users.setActive(donor, false);
        assertNull(users.login("dina@test.com", "donate123").user);
    }

    @Test
    public void fullRequestLifecycle() {
        long id = createDonation(3);
        assertEquals(1, donations.searchAvailable("bag", "School Bags").size());
        assertEquals(0, donations.searchAvailable("bicycle", null).size());

        assertNull(requests.create(id, receiverA, 2, "For my two kids"));
        assertNotNull("duplicate open request blocked", requests.create(id, receiverA, 1, ""));
        assertNotNull("donor can't request own item", requests.create(id, donor, 1, ""));
        assertNotNull("can't exceed available", requests.create(id, receiverB, 4, ""));
        assertNull(requests.create(id, receiverB, 2, ""));
        assertEquals(2, notifications.unreadCount(donor));

        DonationRequest a = requests.getForReceiver(receiverA, null).get(0);
        assertNull(requests.approve(a.id));
        Donation after = donations.getById(id);
        assertEquals(1, after.availableQuantity);
        assertTrue(after.isAvailable());

        // B asked for 2 but only 1 is left, so it is closed automatically.
        DonationRequest b = requests.getForReceiver(receiverB, null).get(0);
        assertEquals(DonationRequest.STATUS_REJECTED, b.status);

        assertNotNull("rejected request cannot be completed", requests.complete(b.id));
        assertNull(requests.complete(a.id));
        ImpactStats stats = requests.getStats(-1, null);
        assertEquals(1, stats.successfulDonations);
        assertEquals(2, stats.itemsDonated);
        assertEquals(1, requests.getHistory(donor).size());
        assertEquals(1, requests.getHistory(receiverA).size());

        assertNotNull("history items can't be deleted", donations.delete(id));
    }

    @Test
    public void approvingLastUnitMarksClaimed() {
        long id = createDonation(1);
        assertNull(requests.create(id, receiverA, 1, ""));
        long reqId = requests.getForDonor(donor, DonationRequest.STATUS_PENDING).get(0).id;
        assertNull(requests.approve(reqId));
        Donation d = donations.getById(id);
        assertEquals(Donation.STATUS_CLAIMED, d.status);
        assertFalse(d.isAvailable());
        assertTrue(donations.searchAvailable(null, null).isEmpty());
    }

    @Test
    public void editQuantityRespectsClaimedUnits() {
        long id = createDonation(3);
        requests.create(id, receiverA, 2, "");
        requests.approve(requests.getForDonor(donor, null).get(0).id);
        Donation d = donations.getById(id);
        d.quantity = 1;
        assertNotNull(donations.update(d));
        d.quantity = 5;
        assertNull(donations.update(d));
        assertEquals(3, donations.getById(id).availableQuantity);
    }

    @Test
    public void cancelAndReject() {
        long id = createDonation(2);
        requests.create(id, receiverA, 1, "");
        requests.create(id, receiverB, 1, "");
        List<DonationRequest> pending = requests.getForDonor(donor, DonationRequest.STATUS_PENDING);
        assertEquals(2, pending.size());
        DonationRequest a = requests.getForReceiver(receiverA, null).get(0);
        DonationRequest b = requests.getForReceiver(receiverB, null).get(0);
        assertNull(requests.cancel(a.id));
        assertNull(requests.reject(b.id));
        assertEquals(2, donations.getById(id).availableQuantity);
        assertNull("cancelled request frees receiver to ask again", requests.create(id, receiverA, 1, ""));
        assertNull(donations.delete(id));
    }

    @Test
    public void reportAndAdminRemoval() {
        long id = createDonation(2);
        requests.create(id, receiverA, 1, "");
        assertTrue(donations.report(id, receiverB, "Looks damaged"));
        assertFalse("one report per user", donations.report(id, receiverB, "Again"));
        assertEquals(1, donations.getAllForAdmin(null, true).size());

        donations.removeByAdmin(id, "Item is damaged");
        assertEquals(Donation.STATUS_REMOVED, donations.getById(id).status);
        assertTrue(donations.searchAvailable(null, null).isEmpty());
        assertEquals(DonationRequest.STATUS_REJECTED,
                requests.getForReceiver(receiverA, null).get(0).status);

        donations.restoreByAdmin(id);
        assertEquals(Donation.STATUS_AVAILABLE, donations.getById(id).status);
        assertEquals(0, donations.getById(id).reportCount);
    }

    @Test
    public void deletingUserCascades() {
        long id = createDonation(1);
        requests.create(id, receiverA, 1, "");
        users.delete(donor);
        assertNull(donations.getById(id));
        assertTrue(requests.getForReceiver(receiverA, null).isEmpty());
    }
}
