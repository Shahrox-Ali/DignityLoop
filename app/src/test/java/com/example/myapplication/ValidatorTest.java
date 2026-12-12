package com.example.myapplication;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import com.example.myapplication.util.Validator;

import org.junit.Test;

public class ValidatorTest {

    @Test
    public void email() {
        assertNull(Validator.email("ali@example.com"));
        assertNull(Validator.email("  first.last+tag@mail.co.uk "));
        assertNotNull(Validator.email(""));
        assertNotNull(Validator.email("no-at-sign.com"));
        assertNotNull(Validator.email("a@b"));
    }

    @Test
    public void password() {
        assertNull(Validator.password("donate123"));
        assertEquals("At least 8 characters", Validator.password("ab1"));
        assertEquals("Include at least one number", Validator.password("abcdefgh"));
        assertEquals("Include at least one letter", Validator.password("12345678"));
        assertNotNull(Validator.password(null));
    }

    @Test
    public void confirmPassword() {
        assertNull(Validator.confirmPassword("donate123", "donate123"));
        assertEquals("Passwords do not match", Validator.confirmPassword("donate123", "donate124"));
    }

    @Test
    public void phone() {
        assertNull(Validator.phone("03001234567"));
        assertNull(Validator.phone("+92 300 1234567"));
        assertNotNull(Validator.phone("12345"));
        assertNotNull(Validator.phone("abc1234567"));
    }

    @Test
    public void name() {
        assertNull(Validator.name("Ayesha Khan"));
        assertNotNull(Validator.name("A"));
        assertNotNull(Validator.name("R2D2"));
    }

    @Test
    public void quantity() {
        assertNull(Validator.quantity("3", 1, 10));
        assertNotNull(Validator.quantity("0", 1, 10));
        assertNotNull(Validator.quantity("11", 1, 10));
        assertNotNull(Validator.quantity("two", 1, 10));
        assertNotNull(Validator.quantity("", 1, 10));
    }

    @Test
    public void listingText() {
        assertNull(Validator.title("Winter jacket"));
        assertNotNull(Validator.title("ab"));
        assertNull(Validator.description("Warm jacket, size M, worn twice."));
        assertNotNull(Validator.description("ok"));
    }
}
