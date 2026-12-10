package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.models.MsiStatus;
import lombok.RequiredArgsConstructor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads an NGS report PDF locally (PDFBox, no external service) and picks out the panel findings the model uses.
 * Conservative: a gene counts only on a line that reports a variant and does not say it was not detected.
 * The doctor reviews and signs the parsed report like any other result.
 */
@Component
@RequiredArgsConstructor
public class NgsPdfParser {

    private static final Pattern VARIANT = Pattern.compile("(?i)(mutat|variant|p\\.[A-Z*]|c\\.\\d|pathogenic|detected|positive|deletion|insertion|frameshift|missense|nonsense|splice)");
    private static final Pattern NEGATIVE = Pattern.compile("(?i)(not detected|no (pathogenic )?(variant|mutation|alteration)s?|wild[- ]?type|negative|not identified|benign|VUS|uncertain significance)");
    private static final Pattern TMB = Pattern.compile("(?i)(?:TMB|tumou?r mutational burden)[^0-9\\n]{0,40}(\\d{1,3}(?:\\.\\d+)?)");
    private static final Pattern MSI_H = Pattern.compile("(?i)(MSI[- ]?H\\b|MSI[- ]?high|microsatellite instab\\w*[- ]?high|microsatellite unstable)");
    private static final Pattern MSS = Pattern.compile("(?i)(\\bMSS\\b|microsatellite stable|MSI[- ]?low|MSI[- ]?stable)");

    private final AppProperties props;

    public record Parsed(List<String> genes, List<String> cnvs, List<String> fusions, Double tmb, MsiStatus msi,
                         List<String> signatures, List<String> warnings) { }

    public Parsed parse(byte[] pdf) {
        String text;
        try (PDDocument doc = Loader.loadPDF(pdf)) {
            text = new PDFTextStripper().getText(doc);
        } catch (IOException e) {
            throw new BusinessRuleException("PDF_UNREADABLE", "This PDF could not be read. Enter the NGS findings by hand.", "file");
        }
        return parseText(text);
    }

    Parsed parseText(String text) {
        List<String> warnings = new ArrayList<>();
        Set<String> genes = new LinkedHashSet<>();
        Set<String> cnvs = new LinkedHashSet<>();
        Set<String> fusions = new LinkedHashSet<>();
        Set<String> signatures = new LinkedHashSet<>();
        String[] lines = text.split("\\R");
        for (String line : lines) {
            if (line.isBlank()) {
                continue;
            }
            boolean negative = NEGATIVE.matcher(line).find();
            for (String gene : props.cup().genes()) {
                if (word(gene).matcher(line).find() && VARIANT.matcher(line).find() && !negative
                        && !line.toLowerCase(Locale.ROOT).contains("amplif") && !line.toLowerCase(Locale.ROOT).contains("fusion")) {
                    genes.add(gene);
                }
            }
            for (String cnv : props.cup().cnvs()) {
                String[] parts = cnv.split("\\s+");
                String g = parts[0];
                String kind = parts.length > 1 ? parts[1].toLowerCase(Locale.ROOT) : "";
                String lower = line.toLowerCase(Locale.ROOT);
                boolean kindMatch = kind.startsWith("amp") ? lower.contains("amplif") || lower.matches(".*\\bamp\\b.*")
                        : kind.startsWith("del") && (lower.contains("deletion") || lower.contains("loss") || lower.matches(".*\\bdel\\b.*"));
                if (word(g).matcher(line).find() && kindMatch && !negative) {
                    cnvs.add(cnv);
                }
            }
            for (String fusion : props.cup().fusions()) {
                String g = fusion.split("[\\s-]")[0];
                boolean named = fusion.contains("-") ? line.contains(fusion) : word(g).matcher(line).find() && line.toLowerCase(Locale.ROOT).contains("fusion");
                if (named && !negative) {
                    fusions.add(fusion);
                }
            }
            for (String sig : props.cup().signatures()) {
                if (word(sig).matcher(line).find()) {
                    signatures.add(sig);
                }
            }
        }
        Double tmb = null;
        Matcher m = TMB.matcher(text);
        if (m.find()) {
            tmb = Double.parseDouble(m.group(1));
            if (tmb > 500) {
                warnings.add("TMB value " + tmb + " looks wrong and was ignored.");
                tmb = null;
            }
        } else {
            warnings.add("TMB not found in the report.");
        }
        MsiStatus msi = MSI_H.matcher(text).find() ? MsiStatus.MSI_H : MSS.matcher(text).find() ? MsiStatus.MSS : null;
        if (msi == null) {
            warnings.add("MSI status not found in the report.");
        }
        if (genes.isEmpty() && cnvs.isEmpty() && fusions.isEmpty()) {
            warnings.add("No panel alterations recognised. Check the report and enter findings by hand if needed.");
        }
        return new Parsed(List.copyOf(genes), List.copyOf(cnvs), List.copyOf(fusions), tmb, msi, List.copyOf(signatures), warnings);
    }

    private static Pattern word(String token) {
        return Pattern.compile("(?<![A-Za-z0-9])" + Pattern.quote(token) + "(?![A-Za-z0-9])");
    }
}
