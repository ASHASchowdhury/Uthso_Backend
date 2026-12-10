package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.models.CancerSite;

import java.util.List;
import java.util.Map;

/**
 * Textbook associations between recorded findings and primary sites, used only to explain which of the
 * patient's own findings are usually associated with a suggested site. Not the model's internal reasoning.
 */
final class CupKnowledge {

    private CupKnowledge() {
    }

    /** Markers usually positive for a site. A negative result for one of these counts against it. */
    static final Map<CancerSite, List<String>> POSITIVE_MARKERS = Map.of(
            CancerSite.LUNG, List.of("CK7", "TTF-1", "Napsin A"),
            CancerSite.BREAST, List.of("CK7", "GATA3", "ER", "PR"),
            CancerSite.COLORECTAL, List.of("CK20", "CDX2", "SATB2"),
            CancerSite.PANCREATOBILIARY, List.of("CK7", "CK20"),
            CancerSite.OVARY, List.of("CK7", "PAX8", "WT1"),
            CancerSite.PROSTATE, List.of("PSA", "NKX3.1"),
            CancerSite.KIDNEY, List.of("PAX8", "CA IX"),
            CancerSite.MELANOMA, List.of("SOX10", "S100", "Melan-A"));

    /** Markers usually negative for a site. A positive result counts against it. */
    static final Map<CancerSite, List<String>> NEGATIVE_MARKERS = Map.of(
            CancerSite.LUNG, List.of("CK20", "CDX2"),
            CancerSite.COLORECTAL, List.of("CK7", "TTF-1"),
            CancerSite.BREAST, List.of("CK20", "TTF-1"),
            CancerSite.PROSTATE, List.of("CK7", "CK20"),
            CancerSite.MELANOMA, List.of("CK7", "CK20"));

    static final Map<CancerSite, List<String>> GENOMIC = Map.of(
            CancerSite.LUNG, List.of("EGFR", "STK11", "KEAP1", "KRAS", "ALK fusion", "SBS4", "SBS13"),
            CancerSite.BREAST, List.of("PIK3CA", "CDH1", "GATA3", "ERBB2 amp", "CCND1 amp", "BRCA1", "BRCA2", "SBS2", "SBS13"),
            CancerSite.COLORECTAL, List.of("APC", "KRAS", "SMAD4", "BRAF", "MSI_H"),
            CancerSite.PANCREATOBILIARY, List.of("KRAS", "SMAD4", "CDKN2A", "CDKN2A del", "ARID1A"),
            CancerSite.OVARY, List.of("BRCA1", "BRCA2", "TP53", "SBS3"),
            CancerSite.PROSTATE, List.of("SPOP", "FOXA1", "TMPRSS2-ERG", "AR amp"),
            CancerSite.KIDNEY, List.of("VHL", "PBRM1", "SETD2", "BAP1"),
            CancerSite.MELANOMA, List.of("BRAF", "NRAS", "NF1", "SBS7a"));
}
