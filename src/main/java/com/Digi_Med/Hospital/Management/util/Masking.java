package com.Digi_Med.Hospital.Management.util;

/** Display masking for identifiers shown to roles without clinical access. */
public final class Masking {

    private Masking() {
    }

    /** "01712345678" -> "•••••••5678". */
    public static String lastFour(String value) {
        if (value == null || value.isBlank()) {
            return value;
        }
        String v = value.trim();
        if (v.length() <= 4) {
            return v;
        }
        return "•".repeat(v.length() - 4) + v.substring(v.length() - 4);
    }
}
