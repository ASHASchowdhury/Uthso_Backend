package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Retrieval over one patient's own record plus approved guidelines. Runs entirely in-process: lexical scoring
 * (idf-weighted term overlap) keeps it explainable and needs no external embedding service.
 */
@Component
@RequiredArgsConstructor
public class RecordRetriever {

    public record Chunk(SourceRef source, String text) { }

    public record Hit(Chunk chunk, double score) { }

    private static final Set<String> STOP = Set.of("the", "a", "an", "of", "and", "or", "is", "are", "was", "were", "what",
            "which", "when", "who", "how", "her", "his", "their", "patient", "patients", "for", "to", "in", "on", "at", "with",
            "any", "does", "did", "has", "have", "had", "be", "been", "this", "that", "it", "its", "last", "latest", "most",
            "recent", "me", "show", "tell", "about", "do", "from", "by", "there", "as", "she", "he", "they");

    private static final Map<String, String> SYNONYMS = Map.ofEntries(
            Map.entry("hb", "haemoglobin"), Map.entry("hemoglobin", "haemoglobin"), Map.entry("hgb", "haemoglobin"),
            Map.entry("tumor", "tumour"), Map.entry("wbc", "white"), Map.entry("plt", "platelets"),
            Map.entry("platelet", "platelets"), Map.entry("ca125", "ca-125"), Map.entry("pet", "pet-ct"),
            Map.entry("petct", "pet-ct"), Map.entry("meds", "medication"), Map.entry("medications", "medication"),
            Map.entry("drugs", "medication"), Map.entry("allergy", "allergies"), Map.entry("biopsy", "pathology"),
            Map.entry("genomic", "ngs"), Map.entry("genomics", "ngs"), Map.entry("mutation", "ngs"),
            Map.entry("mutations", "ngs"), Map.entry("ai", "suggestion"), Map.entry("creatinine", "creatinine"));

    private final PatientRepository patients;
    private final LabResultRepository labs;
    private final PathologyReportRepository pathology;
    private final ImagingReportRepository imaging;
    private final NgsReportRepository ngs;
    private final NoteRepository notes;
    private final ProblemRepository problems;
    private final MedicationRepository medications;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final GuidelineDocumentRepository guidelines;

    /** Call inside a read-only transaction. */
    public List<Chunk> chunks(Long patientId) {
        Patient p = patients.findById(patientId).orElseThrow();
        List<Chunk> out = new ArrayList<>();
        out.add(new Chunk(new SourceRef("PATIENT", p.getId(), "Patient summary", p.getUpdatedAt(), null),
                "Diagnosis: " + nz(p.getDiagnosis()) + ". " + nz(p.getDiagnosisDetail()) + " Stage: " + nz(p.getStage())
                        + ". Allergies: " + (p.getAllergies() == null ? "not recorded" : p.getAllergies())
                        + ". ECOG: " + (p.getEcog() == null ? "not recorded" : p.getEcog()) + ". Care phase: " + p.getCarePhase()
                        + (p.getConfirmedPrimarySite() == null ? "" : ". Confirmed primary: " + p.getConfirmedPrimarySite().label())));
        labs.findByPatientIdOrderByReportedAtDesc(patientId).stream().filter(l -> !l.isEnteredInError()).forEach(l ->
                out.add(new Chunk(RecordMapper.source(l), "Lab " + l.getTestName() + (l.getPanel() == null ? "" : " (" + l.getPanel() + ")")
                        + ": " + l.getValueText() + (l.getUnit() == null ? "" : " " + l.getUnit())
                        + (l.getRangeText() == null ? "" : ", range " + l.getRangeText())
                        + (RecordMapper.flagLetter(l) == null ? "" : ", flag " + RecordMapper.flagLetter(l))
                        + (l.isCritical() ? ", CRITICAL" + (l.getAcknowledgedAt() == null ? " not yet acknowledged" : " acknowledged") : "") + ".")));
        pathology.findByPatientIdOrderByReportedAtDesc(patientId).stream().filter(r -> !r.isEnteredInError()).forEach(r -> {
            String ihc = r.getIhcResults().stream().filter(i -> i.getResult() != IhcStatus.NOT_TESTED)
                    .map(i -> i.getMarker() + (i.getResult() == IhcStatus.POS ? " positive" : " negative")).collect(Collectors.joining(", "));
            out.add(new Chunk(CupReadinessCalculator.Sources.of(r), "Pathology " + r.getTitle() + ". Specimen: " + nz(r.getSpecimen())
                    + ". " + nz(r.getDiagnosisText()) + (ihc.isEmpty() ? "" : " IHC: " + ihc + ".") + " " + cut(r.getReportText(), 1500)));
        });
        imaging.findByPatientIdOrderByReportedAtDesc(patientId).stream().filter(r -> !r.isEnteredInError()).forEach(r ->
                out.add(new Chunk(CupReadinessCalculator.Sources.of(r), "Imaging " + r.getModality().name().replace('_', '-') + " "
                        + r.getTitle() + ". Impression: " + nz(r.getImpression()) + " " + cut(r.getReportText(), 1500))));
        ngs.findByPatientIdOrderByReportedAtDesc(patientId).stream().filter(r -> !r.isEnteredInError()).forEach(r ->
                out.add(new Chunk(CupReadinessCalculator.Sources.of(r), "NGS genomics panel: genes " + String.join(", ", r.getGenes())
                        + "; CNVs " + String.join(", ", r.getCnvs()) + "; fusions " + String.join(", ", r.getFusions())
                        + "; TMB " + (r.getTmb() == null ? "not reported" : r.getTmb() + " mut/Mb")
                        + "; MSI " + (r.getMsi() == null ? "not reported" : r.getMsi()) + ".")));
        notes.findSignedForPatient(patientId).forEach(n -> out.add(new Chunk(RecordMapper.source(n),
                "Note " + n.getTitle() + ": " + cut(n.getText(), 2000))));
        problems.findByPatientIdOrderByActiveDescCreatedAtAsc(patientId).forEach(pr -> out.add(new Chunk(
                new SourceRef("PROBLEM", pr.getId(), "Problem list", pr.getCreatedAt(), null),
                (pr.isActive() ? "Active problem: " : "Resolved problem: ") + pr.getName())));
        medications.findByPatientIdOrderByActiveDescCreatedAtAsc(patientId).forEach(m -> out.add(new Chunk(
                new SourceRef("MEDICATION", m.getId(), "Medication list", m.getCreatedAt(), null),
                (m.isActive() ? "Current medication: " : "Stopped medication: ") + m.getName() + " " + nz(m.getDose()) + " "
                        + nz(m.getFrequency()) + " " + nz(m.getRoute()))));
        for (CupCase c : cupCases.findByPatientIdOrderByCreatedAtAsc(patientId)) {
            Set<Long> signed = decisions.findForCase(c.getId()).stream().filter(d -> d.getPrediction() != null)
                    .map(d -> d.getPrediction().getId()).collect(Collectors.toSet());
            predictions.findByCupCaseIdOrderByCreatedAtAsc(c.getId()).forEach(pr -> out.add(new Chunk(
                    new SourceRef("AI_RESULT", c.getId(), "CUP origin analysis " + pr.getModelVersion(), pr.getCreatedAt(), null),
                    "AI suggestion (CUP origin, model " + pr.getModelVersion() + ", Stage " + pr.getStage()
                            + (signed.contains(pr.getId()) ? ", reviewed by doctor" : ", not yet signed by a doctor") + "): "
                            + pr.getTop3().stream().map(s -> s.site().label() + " " + Math.round(s.probability() * 100) + "%")
                            .collect(Collectors.joining(", ")) + ".")));
            decisions.findActive(c.getId()).ifPresent(d -> out.add(new Chunk(
                    new SourceRef("AI_RESULT", c.getId(), "Signed CUP decision", d.getSignedAt(), d.getSignedBy().getFullName()),
                    "Doctor's signed CUP decision: " + (d.getSite() == null ? "referred to tumour board" : "primary " + d.getSite().label())
                            + (d.getNextStep() == null ? "" : ". Next step: " + d.getNextStep()))));
        }
        for (GuidelineDocument g : guidelines.findByApprovedTrue()) {
            int i = 0;
            for (String para : g.getContent().split("\\n\\s*\\n")) {
                if (!para.isBlank()) {
                    out.add(new Chunk(new SourceRef("GUIDELINE", g.getId(), g.getTitle() + " v" + g.getDocVersion() + " §" + (++i),
                            g.getApprovedAt(), g.getApprovedBy()), para.strip()));
                }
            }
        }
        return out;
    }

    public List<Hit> search(List<Chunk> chunks, String query, int limit) {
        Set<String> q = terms(query);
        if (q.isEmpty() || chunks.isEmpty()) {
            return List.of();
        }
        List<Set<String>> docTerms = chunks.stream().map(c -> terms(c.text() + " " + c.source().label())).toList();
        Map<String, Integer> df = new HashMap<>();
        docTerms.forEach(ts -> ts.forEach(t -> df.merge(t, 1, Integer::sum)));
        int n = chunks.size();
        List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            Set<String> ts = docTerms.get(i);
            double score = 0;
            for (String t : q) {
                if (ts.contains(t)) {
                    score += Math.log(1.0 + (double) n / df.get(t));
                }
            }
            if (score > 0) {
                // newer evidence first among equals
                Instant d = chunks.get(i).source().date();
                double recency = d == null ? 0 : d.getEpochSecond() / 1e12;
                hits.add(new Hit(chunks.get(i), score + recency));
            }
        }
        hits.sort(Comparator.comparingDouble(Hit::score).reversed());
        return hits.subList(0, Math.min(limit, hits.size()));
    }

    static Set<String> terms(String text) {
        Set<String> out = new LinkedHashSet<>();
        for (String raw : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}\\-]+")) {
            String t = raw.replaceAll("^-+|-+$", "");
            if (t.length() < 2 || STOP.contains(t)) {
                continue;
            }
            out.add(SYNONYMS.getOrDefault(t, t));
        }
        return out;
    }

    private static String nz(Object o) {
        return o == null ? "" : o.toString();
    }

    private static String cut(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
