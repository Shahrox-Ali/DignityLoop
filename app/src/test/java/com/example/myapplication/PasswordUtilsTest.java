package com.example.myapplication;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import com.example.myapplication.util.PasswordUtils;

import org.junit.Test;

public class PasswordUtilsTest {

    @Test
    public void hashIsDeterministicForSameSalt() {
        String salt = PasswordUtils.generateSalt();
        assertEquals(PasswordUtils.hash("donate123", salt), PasswordUtils.hash("donate123", salt));
    }

    @Test
    public void differentSaltsGiveDifferentHashes() {
        assertNotEquals(PasswordUtils.hash("donate123", PasswordUtils.generateSalt()),
                PasswordUtils.hash("donate123", PasswordUtils.generateSalt()));
    }

    @Test
    public void verify() {
        String salt = PasswordUtils.generateSalt();
        String hash = PasswordUtils.hash("donate123", salt);
        assertTrue(PasswordUtils.verify("donate123", salt, hash));
        assertFalse(PasswordUtils.verify("Donate123", salt, hash));
    }

    @Test
    public void hashDoesNotContainPassword() {
        String hash = PasswordUtils.hash("donate123", PasswordUtils.generateSalt());
        assertFalse(hash.contains("donate123"));
        assertEquals(64, hash.length());
    }
}
