package com.Digi_Med.Hospital.Management.models;

import java.util.Arrays;
import java.util.List;

/** The 8 primary sites the CUP origin model can suggest, plus OTHER_UNKNOWN for doctor decisions only. */
public enum CancerSite {
    LUNG("Lung"), BREAST("Breast"), COLORECTAL("Colorectal"), PANCREATOBILIARY("Pancreatobiliary"),
    OVARY("Ovary"), PROSTATE("Prostate"), KIDNEY("Kidney"), MELANOMA("Melanoma"),
    OTHER_UNKNOWN("Other / unknown");

    private final String label;

    CancerSite(String label) { this.label = label; }

    public String label() { return label; }

    public boolean predictable() { return this != OTHER_UNKNOWN; }

    /** Sites that are anatomically impossible for the patient's sex (model card safeguard). */
    public boolean impossibleFor(Sex sex) {
        return (this == OVARY && sex == Sex.MALE) || (this == PROSTATE && sex == Sex.FEMALE);
    }

    public static List<CancerSite> modelSites() {
        return Arrays.stream(values()).filter(CancerSite::predictable).toList();
    }
}
