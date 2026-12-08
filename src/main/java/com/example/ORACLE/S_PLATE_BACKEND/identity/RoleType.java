package com.example.ORACLE.S_PLATE_BACKEND.identity;

import java.util.Locale;

public enum RoleType {
    BUYER,
    SELLER,
    DELIVERY,
    ADMIN;

    public static RoleType fromStringOrNull(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String normalized = raw.trim().toUpperCase(Locale.ROOT);
        if (normalized.startsWith("ROLE_")) {
            normalized = normalized.substring(5);
        }
        try {
            return RoleType.valueOf(normalized);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    public String authority() {
        return "ROLE_" + name();
    }

    public String legacyName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
