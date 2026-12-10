package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.dtos.AiModelDtos;
import com.Digi_Med.Hospital.Management.dtos.PageResponse;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AiModelService;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.util.Json;
import com.Digi_Med.Hospital.Management.util.NidCrypto;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class AiModelServiceImpl implements AiModelService {

    private static final int CSV_MAX_ROWS = 100_000;

    /** Metrics the card shows, in order: key in results.json "metrics" → label. */
    private static final LinkedHashMap<String, String> METRICS = new LinkedHashMap<>();

    static {
        METRICS.put("top1_accuracy", "Top-1 accuracy");
        METRICS.put("top3_accuracy", "Top-3 accuracy");
        METRICS.put("stage1_top1_accuracy", "Stage 1 (no NGS) top-1 accuracy");
        METRICS.put("stage2_top1_accuracy", "Stage 2 (with NGS) top-1 accuracy");
        METRICS.put("site_set_coverage", "90% site set: true primary inside the set");
        METRICS.put("mean_site_set_size", "90% site set: average number of sites");
        METRICS.put("calibration_ece", "Calibration error (ECE)");
        METRICS.put("test_cases", "Test cases");
    }

    private final AiModelVersionRepository versions;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final AuditEventRepository auditEvents;
    private final PatientRepository patients;
    private final CupCaseRepository cupCases;
    private final NidCrypto nidCrypto;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final AppProperties props;
    private final Clock clock;

    // ------------------------------------------------------------------ models and card

    @Override
    @Transactional(readOnly = true)
    public List<AiModelDtos.ModelSummary> models() {
        return versions.findAllByOrderByReleasedAtDesc().stream().map(AiModelServiceImpl::summary).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public AiModelDtos.Card card(String version) {
        AiModelVersion v = (version == null ? versions.findFirstByActiveTrue() : versions.findByVersion(version))
                .orElseThrow(() -> new NotFoundException("AI model version", version == null ? "active" : version));
        JsonNode results = v.getResultsJson() == null ? null : Json.read(v.getResultsJson(), JsonNode.class);
        if (results != null && results.isEmpty()) {
            results = null; // released without evaluation results
        }
        JsonNode metricsNode = results == null ? null : results.path("metrics");
        boolean synthetic = results == null || results.path("synthetic").asBoolean(true);

        List<AiModelDtos.Metric> metrics = METRICS.entrySet().stream().map(e -> {
            JsonNode n = metricsNode == null ? null : metricsNode.get(e.getKey());
            if (n == null || !n.isNumber()) {
                return new AiModelDtos.Metric(e.getKey(), e.getValue(), AiModelDtos.TEST_RESULT, true);
            }
            return new AiModelDtos.Metric(e.getKey(), e.getValue(), format(e.getKey(), n.asDouble()), false);
        }).toList();

        List<AiModelDtos.SiteMetric> perSite = new ArrayList<>();
        JsonNode sites = results == null ? null : results.get("per_site");
        for (CancerSite s : CancerSite.modelSites()) {
            JsonNode row = null;
            if (sites != null && sites.isArray()) {
                for (JsonNode r : sites) {
                    if (s.name().equalsIgnoreCase(r.path("site").asText())) row = r;
                }
            }
            perSite.add(new AiModelDtos.SiteMetric(s.name(), s.label(),
                    row == null || !row.has("n") ? AiModelDtos.TEST_RESULT : row.get("n").asText(),
                    row == null || !row.has("sensitivity") ? AiModelDtos.TEST_RESULT : pct(row.get("sensitivity").asDouble()),
                    row == null || !row.has("precision") ? AiModelDtos.TEST_RESULT : pct(row.get("precision").asDouble())));
        }
        String datasetNote = results == null ? "No evaluation results uploaded for this release. Figures show " + AiModelDtos.TEST_RESULT + "."
                : synthetic ? "Evaluated on synthetic or retrospective research data only. Not clinically validated."
                : results.path("dataset").path("description").asText("Evaluation dataset described in the release notes.");

        AppProperties.Cup cup = props.cup();
        Map<String, List<String>> inputs = new LinkedHashMap<>();
        inputs.put("Model 1 (Day 0)", List.of("Pathology and imaging report text, with sentences naming a suspected primary hidden",
                "IHC markers: " + String.join(", ", cup.ihcMarkers()), "Age and sex"));
        inputs.put("Model 2 (with NGS)", List.of("Genes: " + String.join(", ", cup.genes()), "CNVs: " + String.join(", ", cup.cnvs()),
                "Fusions: " + String.join(", ", cup.fusions()), "TMB, MSI status", "Mutational signatures: " + String.join(", ", cup.signatures())));

        return new AiModelDtos.Card(v.getVersion(), v.getStatus().name(), v.getStatusLine(), v.isActive(), v.getReleasedAt(),
                v.getPurpose(),
                "Suggests the most likely primary site for carcinoma of unknown primary, to support (not replace) the oncologist and tumour board.",
                List.of("Diagnosing cancer", "Choosing treatment on its own", "Patients under 18", "Tumours outside the "
                        + CancerSite.modelSites().size() + " sites it was trained on"),
                inputs,
                List.of("Top 3 sites with probabilities", "90% site set (or 'refer to tumour board' when no small set covers 90%)",
                        "Whether Model 1 and Model 2 agree", "Low-confidence warning"),
                metrics, perSite, datasetNote, synthetic,
                List.of("Trained on " + CancerSite.modelSites().size() + " primary sites; any other primary shows as one of these with low confidence.",
                        "Performance in the Bangladeshi population is not yet measured.",
                        "Stage 1 (no NGS) is less accurate than Stage 2.",
                        "Report wording differs between hospitals; outside reports may be read less well."),
                List.of("The doctor confirms every input before a run.",
                        "Sentences naming a suspected primary are hidden so the model reads findings, not the guess.",
                        "Sites impossible for the patient's sex are removed.",
                        "Every result shows its model version and sources, and says when the AI is unsure.",
                        "Nothing enters the record until a doctor signs a decision.",
                        "Every view, change and AI run is audited.",
                        "Runs on the hospital's own servers; patient data does not leave them."));
    }

    private static String format(String key, double v) {
        return switch (key) {
            case "test_cases" -> String.valueOf((long) v);
            case "mean_site_set_size" -> String.format(Locale.ROOT, "%.1f", v);
            case "calibration_ece" -> String.format(Locale.ROOT, "%.3f", v);
            default -> pct(v);
        };
    }

    private static String pct(double v) {
        return Math.round(v <= 1 ? v * 100 : v) + "%";
    }

    @Override
    @Transactional
    public AiModelDtos.ModelSummary release(String version, AiModelVersion.Status status, String statusLine, String purpose,
                                            byte[] resultsJson, boolean activate) {
        if (version == null || !version.matches("[A-Za-z0-9._-]{1,40}")) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Version must be 1-40 letters, digits, dots or dashes", "version");
        }
        if (versions.findByVersion(version).isPresent()) {
            throw new ConflictException("VERSION_EXISTS", "Model version " + version + " is already registered.");
        }
        String json = "{}";
        if (resultsJson != null && resultsJson.length > 0) {
            String text = new String(resultsJson, StandardCharsets.UTF_8);
            JsonNode node;
            try {
                node = Json.MAPPER.readTree(text);
            } catch (IOException e) {
                throw new BusinessRuleException("INVALID_RESULTS", "results.json is not valid JSON", "results");
            }
            if (!node.isObject()) {
                throw new BusinessRuleException("INVALID_RESULTS", "results.json must be a JSON object", "results");
            }
            json = node.toString();
        }
        if (activate) {
            versions.deactivateAll();
        }
        AiModelVersion v = new AiModelVersion();
        v.setVersion(version);
        v.setStatus(status == null ? AiModelVersion.Status.RESEARCH_PROTOTYPE : status);
        v.setStatusLine(statusLine == null ? "Research prototype. Not clinically validated." : statusLine);
        v.setPurpose(purpose);
        v.setResultsJson(json);
        v.setActive(activate);
        v.setReleasedAt(clock.instant());
        v.setUploadedById(currentUser.id());
        versions.save(v);
        audit.record("MODEL_RELEASE", "AiModelVersion", v.getId(), null, version + (activate ? " (active)" : "") + ("{}".equals(json) ? ", no results" : ""));
        return summary(v);
    }

    @Override
    @Transactional
    public AiModelDtos.ModelSummary activate(String version) {
        AiModelVersion v = versions.findByVersion(version).orElseThrow(() -> new NotFoundException("AI model version", version));
        if (v.getStatus() == AiModelVersion.Status.RETIRED) {
            throw new BusinessRuleException("MODEL_RETIRED", "A retired model cannot be made active.");
        }
        versions.deactivateAll();
        v.setActive(true);
        audit.record("MODEL_ACTIVATE", "AiModelVersion", v.getId(), null, version);
        return summary(v);
    }

    private static AiModelDtos.ModelSummary summary(AiModelVersion v) {
        return new AiModelDtos.ModelSummary(v.getId(), v.getVersion(), v.getStatus().name(), v.getStatusLine(), v.isActive(), v.getReleasedAt());
    }

    // ------------------------------------------------------------------ usage and audit

    @Override
    @Transactional(readOnly = true)
    public AiModelDtos.Usage usage(LocalDate from, LocalDate to, boolean mineOnly) {
        Instant f = start(from == null ? LocalDate.now(clock).minusDays(30) : from);
        Instant t = start((to == null ? LocalDate.now(clock) : to).plusDays(1));
        Long userId = mineOnly ? currentUser.id() : null;
        List<CupPrediction> runs = predictions.findBetween(f, t).stream()
                .filter(p -> userId == null || p.getRunBy().getId().equals(userId)).toList();
        List<ReviewDecision> signed = decisions.findSignedBetween(f, t, userId);
        Map<ReviewDecision.Choice, Long> byChoice = signed.stream().collect(Collectors.groupingBy(ReviewDecision::getChoice, Collectors.counting()));
        long agree = byChoice.getOrDefault(ReviewDecision.Choice.AGREE, 0L);
        long different = byChoice.getOrDefault(ReviewDecision.Choice.DIFFERENT, 0L);
        String rate = agree + different == 0 ? "No decisions yet" : Math.round(100.0 * agree / (agree + different)) + "%";
        return new AiModelDtos.Usage(f, t, runs.size(), runs.stream().filter(p -> p.getStage() == 1).count(),
                runs.stream().filter(p -> p.getStage() == 2).count(), runs.stream().filter(CupPrediction::isLowConfidence).count(),
                runs.stream().filter(p -> p.getAgreement() == CupPrediction.Agreement.DISAGREE).count(), signed.size(), agree, different,
                byChoice.getOrDefault(ReviewDecision.Choice.BOARD, 0L), byChoice.getOrDefault(ReviewDecision.Choice.BOARD_CONSENSUS, 0L),
                rate, runs.stream().collect(Collectors.groupingBy(CupPrediction::getModelVersion, TreeMap::new, Collectors.counting())));
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<AiModelDtos.AuditView> audit(Long patientId, Long userId, String action, LocalDate from, LocalDate to,
                                                     int page, int size) {
        Instant f = start(from == null ? LocalDate.now(clock).minusDays(7) : from);
        Instant t = start((to == null ? LocalDate.now(clock) : to).plusDays(1));
        Page<AuditEvent> p = auditEvents.search(patientId, userId, action == null || action.isBlank() ? null : action.toUpperCase(Locale.ROOT),
                f, t, PageRequest.of(Math.max(0, page), PageResponse.size(size)));
        audit.recordView("AuditLog", "search", patientId, "page " + page);
        return PageResponse.of(p.getContent().stream().map(AiModelServiceImpl::auditView).toList(), p.getNumber(), p.getSize(),
                p.getTotalElements(), "at,desc", Map.of());
    }

    private static AiModelDtos.AuditView auditView(AuditEvent e) {
        return new AiModelDtos.AuditView(e.getId(), e.getAt(), e.getUserId(), e.getUsername(), e.getRole(), e.getAction(),
                e.getEntityType(), e.getEntityId(), e.getPatientId(), e.getDetails());
    }

    @Override
    @Transactional(readOnly = true)
    public void exportAuditCsv(LocalDate from, LocalDate to, Writer out) {
        Instant f = start(from == null ? LocalDate.now(clock).minusDays(30) : from);
        Instant t = start((to == null ? LocalDate.now(clock) : to).plusDays(1));
        audit.recordIndependent("EXPORT", "AuditLog", "csv", null, f + " to " + t);
        try {
            out.write("id,at_utc,user_id,username,role,action,entity_type,entity_id,patient_id,details\n");
            int page = 0;
            int written = 0;
            Page<AuditEvent> p;
            do {
                p = auditEvents.search(null, null, null, f, t, PageRequest.of(page++, 1000));
                for (AuditEvent e : p.getContent()) {
                    out.write(String.join(",", String.valueOf(e.getId()), String.valueOf(e.getAt()), csv(e.getUserId()), csv(e.getUsername()),
                            csv(e.getRole()), csv(e.getAction()), csv(e.getEntityType()), csv(e.getEntityId()), csv(e.getPatientId()),
                            csv(e.getDetails())));
                    out.write('\n');
                    written++;
                }
            } while (p.hasNext() && written < CSV_MAX_ROWS);
            out.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** RFC 4180 quoting, and a leading apostrophe so spreadsheets do not run formulas. */
    static String csv(Object o) {
        if (o == null) {
            return "";
        }
        String s = o.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    // ------------------------------------------------------------------ research export

    @Override
    @Transactional(readOnly = true)
    public void exportResearch(Writer out) {
        List<Patient> consented = patients.findByConsentResearchTrue();
        audit.recordIndependent("EXPORT", "ResearchDataset", "jsonl", null, consented.size() + " consented patients");
        LocalDate today = LocalDate.now(clock);
        try {
            for (Patient p : consented) {
                String pseudonym = "R-" + nidCrypto.hash("research-pseudonym:" + p.getId()).substring(0, 16);
                for (CupCase c : cupCases.findByPatientIdOrderByCreatedAtAsc(p.getId())) {
                    Map<Long, ReviewDecision> signedByPrediction = decisions.findForCase(c.getId()).stream()
                            .filter(d -> d.getPrediction() != null)
                            .collect(Collectors.toMap(d -> d.getPrediction().getId(), Function.identity(), (a, b) -> b));
                    Optional<ReviewDecision> active = decisions.findActive(c.getId());
                    for (CupPrediction pr : predictions.findByCupCaseIdOrderByCreatedAtAsc(c.getId())) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        row.put("subject", pseudonym);
                        row.put("age_band", ageBand(p.ageOn(today)));
                        row.put("sex", p.getSex().letter());
                        row.put("stage", pr.getStage());
                        row.put("model_version", pr.getModelVersion());
                        // the masked request: no identifiers, suspected-site sentences hidden
                        row.put("inputs", Json.read(pr.getInputsSnapshot(), JsonNode.class));
                        row.put("ai_top3", pr.getTop3().stream().map(s -> Map.of("site", s.site().name(), "p", s.probability())).toList());
                        row.put("site_set", pr.getSiteSet());
                        row.put("agreement", pr.getAgreement().name());
                        ReviewDecision d = signedByPrediction.get(pr.getId());
                        row.put("doctor_choice", d == null ? null : d.getChoice().name());
                        row.put("doctor_site", d == null || d.getSite() == null ? null : d.getSite().name());
                        row.put("final_site", active.map(x -> x.getSite() == null ? null : x.getSite().name()).orElse(null));
                        row.put("confirmed_primary", p.getConfirmedPrimarySite() == null ? null : p.getConfirmedPrimarySite().name());
                        row.put("confirmed_by", p.getConfirmedPrimaryMethod());
                        out.write(Json.write(row));
                        out.write('\n');
                    }
                }
            }
            out.flush();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String ageBand(int age) {
        int lo = (age / 10) * 10;
        return lo + "-" + (lo + 9);
    }

    private Instant start(LocalDate d) {
        ZoneId zone = clock.getZone();
        return d.atStartOfDay(zone).toInstant();
    }
}
