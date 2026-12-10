package com.Digi_Med.Hospital.Management.util;

import java.util.List;
import java.util.Set;

/** Bangladesh reference data used by registration. */
public final class BdReference {

    /** The 64 districts. Dhaka, Chattogram, Rajshahi, Khulna and Sylhet first, as on the form. */
    public static final List<String> DISTRICTS = List.of(
            "Dhaka", "Chattogram", "Rajshahi", "Khulna", "Sylhet",
            "Bagerhat", "Bandarban", "Barguna", "Barishal", "Bhola", "Bogura", "Brahmanbaria", "Chandpur",
            "Chapai Nawabganj", "Chuadanga", "Cox's Bazar", "Cumilla", "Dinajpur", "Faridpur", "Feni",
            "Gaibandha", "Gazipur", "Gopalganj", "Habiganj", "Jamalpur", "Jashore", "Jhalokathi", "Jhenaidah",
            "Joypurhat", "Khagrachhari", "Kishoreganj", "Kurigram", "Kushtia", "Lakshmipur", "Lalmonirhat",
            "Madaripur", "Magura", "Manikganj", "Meherpur", "Moulvibazar", "Munshiganj", "Mymensingh",
            "Naogaon", "Narail", "Narayanganj", "Narsingdi", "Natore", "Netrokona", "Nilphamari", "Noakhali",
            "Pabna", "Panchagarh", "Patuakhali", "Pirojpur", "Rajbari", "Rangamati", "Rangpur", "Satkhira",
            "Shariatpur", "Sherpur", "Sirajganj", "Sunamganj", "Tangail", "Thakurgaon");

    public static final List<String> BLOOD_GROUPS = List.of("Unknown", "A+", "B+", "O+", "AB+", "A-", "B-", "O-", "AB-");

    public static final String MOBILE_REGEX = "^(?:\\+?88)?01[3-9]\\d{8}$";

    private static final Set<String> DISTRICT_SET = Set.copyOf(DISTRICTS.stream().map(String::toLowerCase).toList());

    private BdReference() {
    }

    public static boolean isDistrict(String value) {
        return value != null && DISTRICT_SET.contains(value.trim().toLowerCase());
    }

    public static String canonicalDistrict(String value) {
        return DISTRICTS.stream().filter(d -> d.equalsIgnoreCase(value.trim())).findFirst().orElse(value);
    }

    /** "+880 1712-345678" / "8801712345678" / "01712345678" -> "01712345678". */
    public static String normalizeMobile(String raw) {
        if (raw == null) {
            return null;
        }
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.startsWith("880")) {
            digits = digits.substring(2);
        } else if (digits.startsWith("88") && digits.length() == 13) {
            digits = digits.substring(2);
        }
        return digits;
    }
}
