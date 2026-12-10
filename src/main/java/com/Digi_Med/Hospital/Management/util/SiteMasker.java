package com.Digi_Med.Hospital.Management.util;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Before Model 1 reads the reports, sentences that name a suspected primary are replaced by
 * [MASKED] so the model cannot copy a clinician's guess. Runs on the server before every run.
 */
public final class SiteMasker {

    public static final String MASK = "[MASKED]";

    private static final List<String> SITE_WORDS = List.of(
            "lung", "pulmonary", "bronch", "breast", "mammary", "colorectal", "colon", "rectal", "rectum",
            "sigmoid", "caecum", "cecum", "bowel", "pancrea", "biliary", "cholangio", "gallbladder",
            "ampulla", "ovary", "ovarian", "fallopian", "prostat", "kidney", "renal", "melanoma");

    private static final Pattern SUSPICION = Pattern.compile(
            "\\b(suggest\\w*|suspect\\w*|suspicious|consistent with|in keeping with|likely|probabl\\w*|favou?r\\w*|"
                    + "query|\\?|possible|possibly|compatible with|primary|origin|could represent|raises)\\b",
            Pattern.CASE_INSENSITIVE);

    private static final Pattern SENTENCE_SPLIT = Pattern.compile("(?<=[.!?;])\\s+|\\n+");

    private SiteMasker() {
    }

    public static String mask(String text) {
        if (text == null || text.isBlank()) {
            return text;
        }
        List<String> out = new ArrayList<>();
        for (String sentence : SENTENCE_SPLIT.split(text.trim())) {
            if (sentence.isBlank()) {
                continue;
            }
            out.add(namesSuspectedSite(sentence) ? MASK : sentence.trim());
        }
        return String.join(" ", out);
    }

    static boolean namesSuspectedSite(String sentence) {
        String lower = sentence.toLowerCase(Locale.ROOT);
        boolean namesSite = SITE_WORDS.stream().anyMatch(lower::contains);
        return namesSite && SUSPICION.matcher(sentence).find();
    }
}
