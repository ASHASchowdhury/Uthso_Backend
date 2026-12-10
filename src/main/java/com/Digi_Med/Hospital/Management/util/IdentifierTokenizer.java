package com.Digi_Med.Hospital.Management.util;

import com.Digi_Med.Hospital.Management.models.Patient;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Replaces patient identifiers with tokens before any text reaches the language model, and puts the
 * name and MRN back in the answer shown to staff. NID and phone numbers are never restored.
 */
public final class IdentifierTokenizer {

    public static final String PATIENT = "[PATIENT]";
    public static final String MRN = "[MRN]";
    public static final String NID = "[NID]";
    public static final String PHONE = "[PHONE]";
    public static final String CONTACT = "[CONTACT]";

    private static final Pattern ANY_MRN = Pattern.compile("\\bPAT-\\d{3,}\\b");
    private static final Pattern ANY_PHONE = Pattern.compile("(?<!\\d)(?:\\+?88)?01[3-9]\\d{8}(?!\\d)");
    private static final Pattern ANY_NID = Pattern.compile("(?<!\\d)(?:\\d{17}|\\d{13}|\\d{10})(?!\\d)");

    private final Map<String, String> replacements = new LinkedHashMap<>();
    private final String fullName;
    private final String mrn;

    public IdentifierTokenizer(Patient p) {
        this.fullName = p.getFullName();
        this.mrn = p.getMrn();
        add(p.getMrn(), MRN);
        add(p.getNid(), NID);
        add(p.getMobile(), PHONE);
        add(p.getEmergencyContactPhone(), PHONE);
        add(p.getEmergencyContactName(), CONTACT);
        add(p.getFullName(), PATIENT);
        add(p.getNameBn(), PATIENT);
        if (p.getFullName() != null) {
            for (String part : p.getFullName().split("\\s+")) {
                if (part.length() >= 3 && !isTitle(part)) {
                    add(part, PATIENT);
                }
            }
        }
    }

    private void add(String value, String token) {
        if (value != null && !value.isBlank()) {
            replacements.putIfAbsent(value.trim(), token);
        }
    }

    private static boolean isTitle(String s) {
        return List.of("mr", "mrs", "ms", "md", "mst", "mohammad", "muhammad", "md.").contains(s.toLowerCase(Locale.ROOT));
    }

    public String tokenize(String text) {
        if (text == null) {
            return null;
        }
        String out = text;
        List<Map.Entry<String, String>> ordered = new ArrayList<>(replacements.entrySet());
        ordered.sort(Comparator.comparingInt((Map.Entry<String, String> e) -> e.getKey().length()).reversed());
        for (Map.Entry<String, String> e : ordered) {
            out = Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(e.getKey()) + "(?![\\p{L}\\d])", Pattern.CASE_INSENSITIVE)
                    .matcher(out).replaceAll(java.util.regex.Matcher.quoteReplacement(e.getValue()));
        }
        out = ANY_MRN.matcher(out).replaceAll(java.util.regex.Matcher.quoteReplacement(MRN));
        out = ANY_PHONE.matcher(out).replaceAll(java.util.regex.Matcher.quoteReplacement(PHONE));
        out = ANY_NID.matcher(out).replaceAll(java.util.regex.Matcher.quoteReplacement(NID));
        return out;
    }

    public String detokenize(String text) {
        if (text == null) {
            return null;
        }
        return text.replace(PATIENT, fullName == null ? "the patient" : fullName).replace(MRN, mrn == null ? "" : mrn);
    }
}
