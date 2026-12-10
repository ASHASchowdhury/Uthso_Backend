package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.models.CancerSite;
import com.Digi_Med.Hospital.Management.models.MsiStatus;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.models.SitePrediction;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.Digi_Med.Hospital.Management.util.IdentifierTokenizer;
import com.Digi_Med.Hospital.Management.util.NidCrypto;
import com.Digi_Med.Hospital.Management.util.SiteMasker;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The rules that keep the AI safe: masking, impossible sites, site sets, tokenising, NID encryption, NGS parsing. */
class SafeguardsTest extends IntegrationTest {

    @Autowired NgsPdfParser ngsParser;
    @Autowired NidCrypto nidCrypto;

    @Test
    void maskerHidesOnlySentencesThatSuggestASite() {
        String masked = SiteMasker.mask("Adenocarcinoma in liver cores. Features are suggestive of a pancreatic primary. No lung lesion seen.");
        assertThat(masked).isEqualTo("Adenocarcinoma in liver cores. [MASKED] No lung lesion seen.");
    }

    @Test
    void impossibleSitesAreRemovedAndTheRestRenormalised() {
        Map<CancerSite, Double> male = CupServiceImpl.possibleOnly(Map.of("OVARY", 0.5, "COLORECTAL", 0.25, "LUNG", 0.25), Sex.MALE);
        assertThat(male).doesNotContainKey(CancerSite.OVARY);
        assertThat(male.get(CancerSite.COLORECTAL)).isEqualTo(0.5);
        Map<CancerSite, Double> female = CupServiceImpl.possibleOnly(Map.of("PROSTATE", 0.6, "BREAST", 0.4), Sex.FEMALE);
        assertThat(female).containsOnlyKeys(CancerSite.BREAST);
    }

    @Test
    void siteSetIsEmptyWhenNoSmallSetCovers90Percent() {
        List<SitePrediction> confident = List.of(new SitePrediction(CancerSite.LUNG, 0.7), new SitePrediction(CancerSite.BREAST, 0.25),
                new SitePrediction(CancerSite.KIDNEY, 0.05));
        assertThat(CupServiceImpl.siteSet(null, confident, Sex.FEMALE)).containsExactly("LUNG", "BREAST");
        List<SitePrediction> flat = List.of(new SitePrediction(CancerSite.LUNG, 0.25), new SitePrediction(CancerSite.BREAST, 0.25),
                new SitePrediction(CancerSite.KIDNEY, 0.25), new SitePrediction(CancerSite.MELANOMA, 0.25));
        assertThat(CupServiceImpl.siteSet(null, flat, Sex.FEMALE)).isEmpty();
    }

    @Test
    void tokenizerReplacesIdentifiersAndRestoresOnlyNameAndMrn() {
        Patient p = new Patient();
        p.setFullName("Arif Rahman");
        p.setMrn("PAT-1004");
        p.setNid("1990123456789");
        p.setMobile("01611000004");
        IdentifierTokenizer t = new IdentifierTokenizer(p);
        String tok = t.tokenize("Arif Rahman (PAT-1004), NID 1990123456789, phone 01611000004. Rahman reports pain.");
        assertThat(tok).doesNotContain("Arif").doesNotContain("Rahman").doesNotContain("PAT-1004")
                .doesNotContain("1990123456789").doesNotContain("01611000004");
        assertThat(t.detokenize("[PATIENT] ([MRN]) [PHONE]")).isEqualTo("Arif Rahman (PAT-1004) [PHONE]");
    }

    @Test
    void nidIsEncryptedRandomlyAndHashedDeterministically() {
        String a = nidCrypto.encrypt("1990123456789");
        String b = nidCrypto.encrypt("1990123456789");
        assertThat(a).isNotEqualTo(b).doesNotContain("1990123456789");
        assertThat(nidCrypto.decrypt(a)).isEqualTo("1990123456789");
        assertThat(nidCrypto.hash("1990123456789")).isEqualTo(nidCrypto.hash("1990123456789"));
    }

    @Test
    void ngsPdfIsParsedConservatively() throws Exception {
        byte[] pdf = pdf(List.of(
                "Comprehensive genomic profile",
                "KRAS p.G12D missense mutation detected",
                "TP53 c.524G>A pathogenic variant",
                "EGFR not detected",
                "ERBB2 amplification detected",
                "Tumour mutational burden: 4.2 mut/Mb",
                "Microsatellite stable (MSS)"));
        NgsPdfParser.Parsed parsed = ngsParser.parse(pdf);
        assertThat(parsed.genes()).containsExactlyInAnyOrder("KRAS", "TP53");
        assertThat(parsed.cnvs()).containsExactly("ERBB2 amp");
        assertThat(parsed.tmb()).isEqualTo(4.2);
        assertThat(parsed.msi()).isEqualTo(MsiStatus.MSS);
    }

    private static byte[] pdf(List<String> lines) throws Exception {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(14);
                cs.newLineAtOffset(50, 750);
                for (String l : lines) {
                    cs.showText(l);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
