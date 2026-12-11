package com.anezium.ringhealth;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import org.junit.Test;

public final class RingRegistrationTest {
    @Test public void unpairedRingCanBeFoundByAdvertisedName() {
        assertTrue(RingRegistration.matches("", "AA:BB:CC:DD:EE:FF", null, "R08_1234"));
        assertTrue(RingRegistration.matches("", "AA:BB:CC:DD:EE:FF", " r08 ", null));
        assertFalse(RingRegistration.matches("", "AA:BB:CC:DD:EE:FF", null, "Headphones"));
        assertFalse(RingRegistration.matches("", "AA:BB:CC:DD:EE:FF", null, null));
    }

    @Test public void savedRingUsesAddressEvenWhenNameIsMissing() {
        assertTrue(RingRegistration.matches("AA:BB:CC:DD:EE:FF", "aa:bb:cc:dd:ee:ff", null, null));
        assertFalse(RingRegistration.matches("AA:BB:CC:DD:EE:FF", "00:11:22:33:44:55", "R08", "R08"));
        assertFalse(RingRegistration.matches("", null, "R08", "R08"));
    }
}
