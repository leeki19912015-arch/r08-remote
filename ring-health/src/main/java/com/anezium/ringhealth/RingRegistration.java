package com.anezium.ringhealth;

import java.util.Locale;

/** Identifies R08 advertisements even before Android has cached a device name. */
final class RingRegistration {
    private RingRegistration() {}

    static boolean isRingName(String name) {
        return name != null && name.trim().toUpperCase(Locale.ROOT).startsWith("R08");
    }

    static boolean matches(String savedAddress, String address, String cachedName, String advertisedName) {
        if (address == null || address.isEmpty()) return false;
        if (savedAddress != null && !savedAddress.isEmpty()) {
            return savedAddress.equalsIgnoreCase(address);
        }
        return isRingName(cachedName) || isRingName(advertisedName);
    }
}
