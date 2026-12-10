package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.client.InferenceClient;
import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.dtos.CupDtos;
import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.InferenceUnavailableException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.*;
import com.Digi_Med.Hospital.Management.util.Hashing;
import com.Digi_Med.Hospital.Management.util.Json;
import com.Digi_Med.Hospital.Management.util.SiteMasker;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CupServiceImpl implements CupService {

    static final double SITE_SET_COVERAGE = 0.90;
    static final int SITE_SET_MAX = 3;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);

    private final PatientRepository patients;
    private final CupCaseRepository cases;
    private final CupCaseInputVersionRepository inputVersions;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final AiModelVersionRepository modelVersions;
    private final UserRepository users;
    private final CupReadinessCalculator readiness;
    private final InferenceClient inference;
    private final NgsPdfParser ngsParser;
    private final DocumentService documentService;
    private final ResultService resultService;
    private final NoteService noteService;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final AppProperties props;
    private final PlatformTransactionManager txManager;
    private final Clock clock;

    // ------------------------------------------------------------------ views

    @Override
    @Transactional(readOnly = true)
    public CupDtos.CaseView caseView(Long patientId) {
        Patient p = patient(patientId);
        audit.recordView("CupCase", patientId, patientId, null);
        Optional<CupCase> c = cases.findFirstByPatientIdOrderByCreatedAtDesc(patientId);
        int age = p.ageOn(LocalDate.now(clock));
        RecordDtos.CupReadiness ready = readiness.compute(patientId);
        if (c.isEmpty()) {
            return new CupDtos.CaseView(null, patientId, p.getFullName(), p.getMrn(), age, p.getSex().label(), "NOT_STARTED",
                    null, false, false, ready, null, null, List.of(), List.of());
        }
        CupCase cc = c.get();
        List<ReviewDecision> all = decisions.findForCase(cc.getId());
        Optional<ReviewDecision> active = decisions.findActive(cc.getId());
        Set<Long> signedPredictions = all.stream().filter(d -> d.getPrediction() != null)
                .map(d -> d.getPrediction().getId()).collect(Collectors.toSet());
        List<CupPrediction> runs = new ArrayList<>(predictions.findByCupCaseIdOrderByCreatedAtAsc(cc.getId()));
        Collections.reverse(runs);
        CupDtos.PredictionView latest = runs.isEmpty() ? null : view(runs.get(0), p, signedPredictions);
        return new CupDtos.CaseView(cc.getId(), patientId, p.getFullName(), p.getMrn(), age, p.getSex().label(),
                cc.getStatus().name(), cc.getVersion(), cc.isOutOfDate(), cc.isStage2RerunOffered(), ready, latest,
                active.map(d -> decisionView(d, true)).orElse(null),
                all.stream().map(d -> decisionView(d, active.map(a -> a.getId().equals(d.getId())).orElse(false))).toList(),
                runs.stream().skip(1).map(r -> view(r, p, signedPredictions)).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public CupDtos.CaseInputs inputs(Long patientId) {
        CupCase c = currentCase(patientId);
        audit.recordView("CupCaseInputs", c.getId(), patientId, "v" + c.getCurrentInputVersion());
        return inputsView(c);
    }

    // ------------------------------------------------------------------ extract / fix / confirm

    @Override
    @Transactional
    public CupDtos.CaseInputs extract(Long patientId) {
        Patient p = patient(patientId);
        if (!p.isCup()) {
            throw new BusinessRuleException("NOT_CUP", "This patient is not on the CUP pathway.");
        }
        PathologyReport path = readiness.latestPathology(patientId).orElseThrow(() ->
                new BusinessRuleException("MISSING_PATHOLOGY", "No biopsy report in the record. Add pathology before extracting."));
        Optional<ImagingReport> pet = readiness.latestPetCt(patientId);
        Optional<NgsReport> ngs = readiness.latestNgs(patientId);

        List<CupDtos.IhcInput> ihc = path.getIhcResults().stream()
                .map(i -> new CupDtos.IhcInput(i.getMarker(), i.getResult(), CupReadinessCalculator.Sources.of(path))).toList();
        CupDtos.CupInputs inputs = new CupDtos.CupInputs(p.ageOn(LocalDate.now(clock)), p.getSex().name(), ihc,
                join(path.getDiagnosisText(), path.getReportText()), CupReadinessCalculator.Sources.of(path),
                pet.map(r -> r.getImpression() != null ? r.getImpression() : r.getReportText()).orElse(null),
                pet.map(CupReadinessCalculator.Sources::of).orElse(null),
                ngs.map(n -> List.copyOf(n.getGenes())).orElse(List.of()),
                ngs.map(n -> List.copyOf(n.getCnvs())).orElse(List.of()),
                ngs.map(n -> List.copyOf(n.getFusions())).orElse(List.of()),
                ngs.map(NgsReport::getTmb).orElse(null), ngs.map(NgsReport::getMsi).orElse(null),
                ngs.map(n -> n.getSignatures() == null ? List.<String>of() : List.copyOf(n.getSignatures())).orElse(List.of()),
                ngs.map(CupReadinessCalculator.Sources::of).orElse(null));

        CupCase c = cases.findFirstByPatientIdOrderByCreatedAtDesc(patientId)
                .filter(x -> x.getStatus() != CupCaseStatus.DECIDED && x.getStatus() != CupCaseStatus.BOARD)
                .orElseGet(() -> {
                    CupCase n = new CupCase();
                    n.setPatient(p);
                    return cases.save(n);
                });
        boolean hadRun = predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId()).isPresent();
        saveVersion(c, inputs, CupCaseInputVersion.Origin.EXTRACTED, List.of("Extracted from the record"), null);
        c.setOutOfDate(hadRun);
        audit.record("EXTRACT", "CupCase", c.getId(), patientId, "inputs v" + c.getCurrentInputVersion());
        cases.flush();
        return inputsView(c);
    }

    @Override
    @Transactional
    public CupDtos.CaseInputs updateInputs(Long patientId, CupDtos.UpdateInputsRequest r) {
        CupCase c = currentCase(patientId);
        requireVersion(c, r.version());
        if (c.getStatus() == CupCaseStatus.DECIDED || c.getStatus() == CupCaseStatus.BOARD) {
            throw new BusinessRuleException("CASE_CLOSED", "A decision is signed for this case. Extract again to start a new analysis.");
        }
        CupDtos.CupInputs before = currentInputs(c);
        CupDtos.CupInputs after = normalise(r.inputs(), before);
        List<String> changes = diff(before, after);
        if (changes.isEmpty()) {
            throw new BusinessRuleException("NO_CHANGES", "Nothing was changed.");
        }
        if (r.reason() == null || r.reason().isBlank()) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Give a reason for the correction.", "reason");
        }
        boolean hadRun = predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId()).isPresent();
        saveVersion(c, after, CupCaseInputVersion.Origin.CORRECTED, changes, r.reason().strip());
        c.setOutOfDate(hadRun);
        audit.record("CORRECT_INPUTS", "CupCase", c.getId(), patientId, String.join("; ", changes) + " | reason: " + r.reason());
        cases.flush();
        return inputsView(c);
    }

    @Override
    @Transactional
    public CupDtos.CaseInputs confirm(Long patientId, CupDtos.VersionRequest r) {
        CupCase c = currentCase(patientId);
        requireVersion(c, r.version());
        if (c.getStatus() != CupCaseStatus.EXTRACTED) {
            throw new ConflictException("ALREADY_CONFIRMED", "These inputs are already confirmed.");
        }
        CupDtos.CupInputs in = currentInputs(c);
        if (in.ihc() == null || in.ihc().stream().allMatch(i -> i.status() == IhcStatus.NOT_TESTED)) {
            throw new BusinessRuleException("MISSING_IHC", "At least one IHC marker must be tested before the AI can run.");
        }
        c.setStatus(CupCaseStatus.CONFIRMED);
        c.setConfirmedBy(users.getReferenceById(currentUser.id()));
        c.setConfirmedAt(clock.instant());
        c.setConfirmedInputVersion(c.getCurrentInputVersion());
        audit.record("CONFIRM_INPUTS", "CupCase", c.getId(), patientId, "inputs v" + c.getCurrentInputVersion());
        cases.flush();
        return inputsView(c);
    }

    // ------------------------------------------------------------------ run

    private record RunPlan(Long caseId, Long caseVersion, int inputVersion, int stage, InferenceClient.PredictRequest request,
                           String snapshot, String hash, String maskedText) { }

    /** Not @Transactional: the model call (up to 30 s) must not hold a database connection. */
    @Override
    public CupDtos.PredictionView run(Long patientId, CupDtos.RunRequest r) {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        RunPlan plan = tx.execute(s -> prepare(patientId, r));
        InferenceClient.PredictResponse response;
        long started = System.nanoTime();
        try {
            response = inference.predict(plan.request());
        } catch (InferenceUnavailableException e) {
            audit.recordIndependent("AI_RUN_FAILED", "CupCase", plan.caseId(), patientId, "inference unavailable");
            throw e;
        }
        long latency = (System.nanoTime() - started) / 1_000_000;
        return tx.execute(s -> persist(patientId, plan, response, latency));
    }

    private RunPlan prepare(Long patientId, CupDtos.RunRequest r) {
        Patient p = patient(patientId);
        CupCase c = currentCase(patientId);
        requireVersion(c, r.version());
        if (c.getStatus() == CupCaseStatus.EXTRACTED || c.getConfirmedInputVersion() == null
                || c.getConfirmedInputVersion() != c.getCurrentInputVersion()) {
            throw new BusinessRuleException("INPUTS_NOT_CONFIRMED", "Check and confirm the inputs before running the AI.");
        }
        if (c.getStatus() == CupCaseStatus.DECIDED || c.getStatus() == CupCaseStatus.BOARD) {
            throw new BusinessRuleException("CASE_CLOSED", "A decision is signed for this case. Extract again to re-run.");
        }
        CupDtos.CupInputs in = currentInputs(c);
        int stage = r.stage() != null ? r.stage() : (in.hasNgs() ? 2 : 1);
        if (stage != 1 && stage != 2) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Stage must be 1 or 2", "stage");
        }
        if (stage == 2 && !in.hasNgs()) {
            throw new BusinessRuleException("NGS_MISSING", "Stage 2 needs NGS results in the confirmed inputs.", "stage");
        }
        String masked = SiteMasker.mask(join(in.pathologyText(), in.imagingText()));
        Map<String, String> ihc = new TreeMap<>();
        in.ihc().stream().filter(i -> i.status() != IhcStatus.NOT_TESTED).forEach(i -> ihc.put(i.marker(), i.status().name()));
        List<String> allowed = CancerSite.modelSites().stream().filter(s -> !s.impossibleFor(p.getSex())).map(Enum::name).toList();
        InferenceClient.PredictRequest req = new InferenceClient.PredictRequest(stage, p.getSex().letter(), in.age(), masked, ihc,
                stage == 2 ? nn(in.genes()) : List.of(), stage == 2 ? nn(in.cnvs()) : List.of(),
                stage == 2 ? nn(in.fusions()) : List.of(), stage == 2 ? in.tmb() : null,
                stage == 2 && in.msi() != null ? in.msi().name() : null, stage == 2 ? nn(in.signatures()) : List.of(), allowed);
        String snapshot = Json.write(req);
        return new RunPlan(c.getId(), c.getVersion(), c.getCurrentInputVersion(), stage, req, snapshot, Hashing.sha256(snapshot), masked);
    }

    private CupDtos.PredictionView persist(Long patientId, RunPlan plan, InferenceClient.PredictResponse res, long latency) {
        Patient p = patient(patientId);
        CupCase c = cases.findById(plan.caseId()).orElseThrow(() -> new NotFoundException("CUP case", plan.caseId()));
        if (!Objects.equals(c.getVersion(), plan.caseVersion())) {
            throw new ConflictException("STALE_VERSION", "The inputs changed while the AI was running. Check them and run again.");
        }
        Map<CancerSite, Double> combined = possibleOnly(res.probabilities(), p.getSex());
        if (combined.isEmpty()) {
            throw new InferenceUnavailableException(new IllegalStateException("No usable sites in model response"));
        }
        List<SitePrediction> ranked = combined.entrySet().stream()
                .sorted(Map.Entry.<CancerSite, Double>comparingByValue().reversed())
                .map(e -> new SitePrediction(e.getKey(), e.getValue())).toList();

        CupPrediction pr = new CupPrediction();
        pr.setCupCase(c);
        pr.setStage(plan.stage());
        pr.setModelVersion(res.modelVersion() != null ? res.modelVersion()
                : modelVersions.findFirstByActiveTrue().map(AiModelVersion::getVersion).orElse("unknown"));
        pr.setInputVersion(plan.inputVersion());
        pr.setInputsSnapshot(plan.snapshot());
        pr.setInputsHash(plan.hash());
        pr.setTop3(new ArrayList<>(ranked.subList(0, Math.min(3, ranked.size()))));
        pr.setSiteSet(siteSet(res.siteSet(), ranked, p.getSex()));
        Top m1 = top(res.model1(), p.getSex());
        pr.setModel1Site(m1.site());
        pr.setModel1Probability(m1.probability());
        pr.setModel1Weight(res.model1() == null || res.model1().weight() == null ? (plan.stage() == 1 ? 1.0 : 0.5) : res.model1().weight());
        boolean m2ran = plan.stage() == 2 && res.model2() != null && res.model2().probabilities() != null;
        pr.setModel2Ran(m2ran);
        if (m2ran) {
            Top m2 = top(res.model2(), p.getSex());
            pr.setModel2Site(m2.site());
            pr.setModel2Probability(m2.probability());
            pr.setModel2Weight(res.model2().weight() == null ? 0.5 : res.model2().weight());
        }
        pr.setAgreement(!m2ran ? CupPrediction.Agreement.MODEL1_ONLY
                : Objects.equals(pr.getModel1Site(), pr.getModel2Site()) ? CupPrediction.Agreement.AGREE : CupPrediction.Agreement.DISAGREE);
        pr.setLowConfidence(ranked.get(0).probability() < props.cup().lowConfidenceThreshold() || pr.getSiteSet().isEmpty());
        pr.setMaskedText(plan.maskedText());
        pr.setDemo(res.demo() == null || res.demo());
        pr.setLatencyMs(res.latencyMs() != null ? res.latencyMs() : latency);
        pr.setRunBy(users.getReferenceById(currentUser.id()));
        predictions.save(pr);

        c.setStatus(CupCaseStatus.RUN);
        c.setOutOfDate(false);
        if (plan.stage() == 2) {
            c.setStage2RerunOffered(false);
        }
        audit.record("AI_RUN", "CupCase", c.getId(), patientId, "stage " + plan.stage() + ", model " + pr.getModelVersion()
                + ", inputs v" + plan.inputVersion() + ", sha256=" + plan.hash() + ", top=" + ranked.get(0).site());
        predictions.flush();
        return view(pr, p, Set.of());
    }

    private record Top(CancerSite site, Double probability) { }

    private static Top top(InferenceClient.ModelOutput out, Sex sex) {
        if (out == null || out.probabilities() == null) {
            return new Top(null, null);
        }
        return possibleOnly(out.probabilities(), sex).entrySet().stream().max(Map.Entry.comparingByValue())
                .map(e -> new Top(e.getKey(), e.getValue())).orElse(new Top(null, null));
    }

    /** Drops unknown keys and sites impossible for the patient's sex, then renormalises to sum 1. */
    static Map<CancerSite, Double> possibleOnly(Map<String, Double> raw, Sex sex) {
        Map<CancerSite, Double> out = new EnumMap<>(CancerSite.class);
        if (raw == null) {
            return out;
        }
        raw.forEach((k, v) -> {
            CancerSite s = parseSite(k);
            if (s != null && s.predictable() && !s.impossibleFor(sex) && v != null && v > 0) {
                out.merge(s, v, Double::sum);
            }
        });
        double total = out.values().stream().mapToDouble(Double::doubleValue).sum();
        if (total > 0) {
            out.replaceAll((k, v) -> v / total);
        }
        return out;
    }

    /** Smallest set of top sites covering 90%, at most 3; empty means "refer to tumour board". */
    static List<String> siteSet(List<String> fromModel, List<SitePrediction> ranked, Sex sex) {
        if (fromModel != null && !fromModel.isEmpty()) {
            return fromModel.stream().map(CupServiceImpl::parseSite).filter(Objects::nonNull)
                    .filter(s -> !s.impossibleFor(sex)).map(Enum::name).distinct().toList();
        }
        List<String> set = new ArrayList<>();
        double cum = 0;
        for (SitePrediction sp : ranked) {
            set.add(sp.site().name());
            cum += sp.probability();
            if (cum >= SITE_SET_COVERAGE) {
                return set.size() <= SITE_SET_MAX ? set : List.of();
            }
        }
        return List.of();
    }

    static CancerSite parseSite(String key) {
        if (key == null) {
            return null;
        }
        String k = key.trim().toUpperCase(Locale.ROOT).replace(' ', '_').replace('-', '_').replace('/', '_');
        try {
            return CancerSite.valueOf(k);
        } catch (IllegalArgumentException e) {
            return switch (k) {
                case "PANCREAS", "PANCREATIC", "BILIARY" -> CancerSite.PANCREATOBILIARY;
                case "COLON", "RECTUM", "CRC" -> CancerSite.COLORECTAL;
                case "OVARIAN" -> CancerSite.OVARY;
                case "RENAL" -> CancerSite.KIDNEY;
                case "SKIN" -> CancerSite.MELANOMA;
                default -> null;
            };
        }
    }

    // ------------------------------------------------------------------ decision

    @Override
    @Transactional
    public CupDtos.DecisionView decide(Long patientId, CupDtos.DecisionRequest r) {
        Patient p = patient(patientId);
        CupCase c = currentCase(patientId);
        requireVersion(c, r.version());
        CupPrediction pred = r.predictionId() == null
                ? predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId()).orElse(null)
                : predictions.findById(r.predictionId()).filter(x -> x.getCupCase().getId().equals(c.getId()))
                .orElseThrow(() -> new NotFoundException("AI result for this case", r.predictionId()));
        Optional<ReviewDecision> active = decisions.findActive(c.getId());
        if (active.isEmpty() && pred == null) {
            throw new BusinessRuleException("NO_AI_RESULT", "Run the analysis before signing a decision.");
        }
        if (active.isEmpty() && c.isOutOfDate()) {
            throw new BusinessRuleException("OUT_OF_DATE", "The inputs changed after this result. Re-run before deciding.");
        }
        if (active.isPresent() && (r.reason() == null || r.reason().isBlank())) {
            throw new BusinessRuleException("VALIDATION_FAILED", "A decision is already signed. Give a reason to replace it.", "reason");
        }
        if (r.choice() == ReviewDecision.Choice.BOARD_CONSENSUS) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Board consensus is recorded from the tumour board.", "choice");
        }
        CancerSite site = switch (r.choice()) {
            case AGREE -> {
                if (pred == null || pred.top() == null) {
                    throw new BusinessRuleException("NO_AI_RESULT", "There is no AI suggestion to agree with.");
                }
                yield pred.top().site();
            }
            case DIFFERENT -> {
                if (r.site() == null) {
                    throw new BusinessRuleException("VALIDATION_FAILED", "Choose the primary site.", "site");
                }
                if (r.site().impossibleFor(p.getSex())) {
                    throw new BusinessRuleException("VALIDATION_FAILED", r.site().label() + " is not possible for this patient.", "site");
                }
                if (r.reason() == null || r.reason().isBlank()) {
                    throw new BusinessRuleException("VALIDATION_FAILED", "Say why you differ from the AI.", "reason");
                }
                yield r.site();
            }
            default -> null; // BOARD
        };

        ReviewDecision d = new ReviewDecision();
        d.setCupCase(c);
        d.setPrediction(pred);
        d.setChoice(r.choice());
        d.setSite(site);
        d.setNextStep(r.nextStep());
        d.setReason(r.reason() == null ? null : r.reason().strip());
        if (pred != null) {
            d.setStage(pred.getStage());
            d.setModelVersion(pred.getModelVersion());
            d.setAiTop3(new ArrayList<>(pred.getTop3()));
            d.setSiteSet(new ArrayList<>(pred.getSiteSet()));
            d.setInputsSnapshot(pred.getInputsSnapshot());
            d.setInputsHash(pred.getInputsHash());
        }
        User me = users.getReferenceById(currentUser.id());
        d.setSignedBy(me);
        d.setSignedAt(clock.instant());
        d.setSupersedes(active.orElse(null));
        decisions.save(d);

        c.setStatus(r.choice() == ReviewDecision.Choice.BOARD ? CupCaseStatus.BOARD : CupCaseStatus.DECIDED);
        noteService.writeSigned(p, me, Note.Type.CUP_DECISION, Note.Origin.MANUAL, "CUP origin decision", decisionNote(d, pred));
        audit.record(active.isPresent() ? "SUPERSEDE_DECISION" : "SIGN_DECISION", "ReviewDecision", d.getId(), patientId,
                r.choice() + (site == null ? "" : " " + site) + (pred == null ? "" : ", model " + pred.getModelVersion()));
        decisions.flush();
        return decisionView(d, true);
    }

    private String decisionNote(ReviewDecision d, CupPrediction pred) {
        StringBuilder sb = new StringBuilder();
        switch (d.getChoice()) {
            case AGREE -> sb.append("Primary site decided: ").append(d.getSite().label()).append(" (agrees with AI suggestion).");
            case DIFFERENT -> sb.append("Primary site decided: ").append(d.getSite().label()).append(" (differs from AI suggestion). Reason: ")
                    .append(d.getReason()).append('.');
            default -> sb.append("Referred to tumour board without a decided primary.");
        }
        if (pred != null) {
            sb.append("\nAI suggestion (").append(pred.getModelVersion()).append(", Stage ").append(pred.getStage())
                    .append(pred.isDemo() ? ", demo model not clinically validated" : "").append("): ")
                    .append(pred.getTop3().stream().map(s -> s.site().label() + " " + pct(s.probability()) + "%").collect(Collectors.joining(", ")))
                    .append('.');
        }
        if (d.getNextStep() != null && !d.getNextStep().isBlank()) {
            sb.append("\nNext step: ").append(d.getNextStep());
        }
        if (d.getSupersedes() != null) {
            sb.append("\nReplaces the decision signed ").append(DATE.format(d.getSupersedes().getSignedAt().atZone(zone())))
                    .append(". Reason: ").append(d.getReason());
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ explain / board summary

    @Override
    @Transactional(readOnly = true)
    public CupDtos.Explanation explain(Long patientId, Long predictionId) {
        CupCase c = currentCase(patientId);
        CupPrediction pred = (predictionId == null ? predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId())
                : predictions.findById(predictionId).filter(x -> x.getCupCase().getId().equals(c.getId())))
                .orElseThrow(() -> new NotFoundException("AI result for this case", predictionId));
        audit.recordView("CupPredictionExplain", pred.getId(), patientId, null);
        CupDtos.CupInputs in = Json.read(inputVersions.findByCupCaseIdAndVersionNo(c.getId(), pred.getInputVersion())
                .orElseThrow().getInputsJson(), CupDtos.CupInputs.class);
        CancerSite site = pred.top().site();
        Map<String, IhcStatus> ihc = new HashMap<>();
        nn(in.ihc()).forEach(i -> ihc.put(i.marker(), i.status()));
        List<String> supporting = new ArrayList<>();
        List<String> against = new ArrayList<>();
        CupKnowledge.POSITIVE_MARKERS.getOrDefault(site, List.of()).forEach(m -> {
            if (ihc.get(m) == IhcStatus.POS) supporting.add(m + " positive");
            if (ihc.get(m) == IhcStatus.NEG) against.add(m + " negative");
        });
        CupKnowledge.NEGATIVE_MARKERS.getOrDefault(site, List.of()).forEach(m -> {
            if (ihc.get(m) == IhcStatus.NEG) supporting.add(m + " negative");
            if (ihc.get(m) == IhcStatus.POS) against.add(m + " positive");
        });
        if (pred.getStage() == 2) {
            Set<String> found = new HashSet<>();
            found.addAll(nn(in.genes()));
            found.addAll(nn(in.cnvs()));
            found.addAll(nn(in.fusions()));
            found.addAll(nn(in.signatures()));
            if (in.msi() != null) found.add(in.msi().name());
            CupKnowledge.GENOMIC.getOrDefault(site, List.of()).stream().filter(found::contains)
                    .forEach(g -> supporting.add(g.equals("MSI_H") ? "MSI-high" : g));
        }
        List<SourceRef> sources = new ArrayList<>();
        Optional.ofNullable(in.pathologySource()).ifPresent(sources::add);
        Optional.ofNullable(in.imagingSource()).ifPresent(sources::add);
        if (pred.getStage() == 2) Optional.ofNullable(in.ngsSource()).ifPresent(sources::add);
        return new CupDtos.Explanation(pred.getId(), site.label(), supporting, against,
                "These are the patient's recorded findings usually associated with " + site.label()
                        + ". They are not the model's internal reasoning."
                        + (pred.isLowConfidence() ? " The AI is unsure about this case." : ""), sources);
    }

    @Override
    @Transactional(readOnly = true)
    public CupDtos.BoardSummary boardSummary(Long patientId) {
        Patient p = patient(patientId);
        CupCase c = currentCase(patientId);
        audit.recordView("CupBoardSummary", c.getId(), patientId, null);
        CupDtos.CupInputs in = currentInputs(c);
        StringBuilder sb = new StringBuilder();
        sb.append(in.age()).append(p.getSex().letter()).append(", carcinoma of unknown primary.\n");
        String pos = nn(in.ihc()).stream().filter(i -> i.status() == IhcStatus.POS).map(CupDtos.IhcInput::marker).collect(Collectors.joining(", "));
        String neg = nn(in.ihc()).stream().filter(i -> i.status() == IhcStatus.NEG).map(CupDtos.IhcInput::marker).collect(Collectors.joining(", "));
        sb.append("IHC: positive ").append(pos.isEmpty() ? "none" : pos).append("; negative ").append(neg.isEmpty() ? "none" : neg).append(".\n");
        if (in.imagingText() != null) sb.append("PET-CT: ").append(firstSentence(in.imagingText())).append('\n');
        if (in.hasNgs()) {
            sb.append("NGS: ").append(nn(in.genes()).isEmpty() ? "no recognised driver" : String.join(", ", in.genes()))
                    .append(in.tmb() == null ? "" : ", TMB " + in.tmb() + " mut/Mb")
                    .append(in.msi() == null ? "" : in.msi() == MsiStatus.MSS ? ", MSS" : ", MSI-high").append(".\n");
        } else {
            sb.append("NGS: not yet available.\n");
        }
        Optional<CupPrediction> pred = predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId());
        pred.ifPresent(pr -> {
            sb.append("AI (").append(pr.getModelVersion()).append(", Stage ").append(pr.getStage())
                    .append(pr.isDemo() ? ", demo data" : "").append("): ")
                    .append(pr.getTop3().stream().map(s -> s.site().label() + " " + pct(s.probability()) + "%").collect(Collectors.joining(", ")))
                    .append(". ").append(agreementText(pr)).append(pr.isLowConfidence() ? " Low confidence." : "")
                    .append(c.isOutOfDate() ? " Inputs changed since this run." : "").append('\n');
        });
        decisions.findActive(c.getId()).ifPresentOrElse(
                d -> sb.append("Lead doctor: ").append(d.getSite() == null ? "referred to board undecided" : d.getSite().label())
                        .append(" (signed ").append(d.getSignedBy().getFullName()).append(").\n"),
                () -> sb.append("Lead doctor decision: pending.\n"));
        sb.append("Question for the board: confirm the most likely primary and plan treatment.");
        List<SourceRef> sources = new ArrayList<>();
        Optional.ofNullable(in.pathologySource()).ifPresent(sources::add);
        Optional.ofNullable(in.imagingSource()).ifPresent(sources::add);
        Optional.ofNullable(in.ngsSource()).ifPresent(sources::add);
        return new CupDtos.BoardSummary(c.getId(), sb.toString(), sources, pred.map(CupPrediction::getModelVersion).orElse(null));
    }

    // ------------------------------------------------------------------ NGS upload

    @Override
    @Transactional
    public CupDtos.NgsUploadResult uploadNgs(Long patientId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Choose the NGS report PDF", "file");
        }
        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        if (!"application/pdf".equals(DocumentServiceImpl.sniff(bytes))) {
            throw new BusinessRuleException("FILE_TYPE", "The NGS report must be a PDF.", "file");
        }
        NgsPdfParser.Parsed parsed = ngsParser.parse(bytes);
        PatientDocument doc = documentService.store(patientId, file.getOriginalFilename(), "application/pdf", bytes,
                new RecordDtos.DocumentUploadMeta(PatientDocument.Type.NGS_REPORT, "NGS report", "NGS laboratory", null, false));
        Long ngsId = resultService.addNgs(patientId, new RecordDtos.NgsRequest(null, parsed.genes(), parsed.cnvs(),
                parsed.fusions(), parsed.tmb(), parsed.msi(), parsed.signatures(), null, "NGS report PDF (" + doc.getFileName() + ")",
                doc.getId())).id();
        boolean offered = cases.findFirstByPatientIdOrderByCreatedAtDesc(patientId).map(CupCase::isStage2RerunOffered).orElse(false);
        return new CupDtos.NgsUploadResult(doc.getId(), ngsId, parsed.genes(), parsed.cnvs(), parsed.fusions(), parsed.tmb(),
                parsed.msi() == null ? null : parsed.msi().name(), parsed.signatures(), parsed.warnings(), offered);
    }

    // ------------------------------------------------------------------ helpers

    private void saveVersion(CupCase c, CupDtos.CupInputs inputs, CupCaseInputVersion.Origin origin, List<String> changes, String reason) {
        int next = c.getCurrentInputVersion() + 1;
        CupCaseInputVersion v = new CupCaseInputVersion();
        v.setCupCase(c);
        v.setVersionNo(next);
        v.setInputsJson(Json.write(inputs));
        v.setOrigin(origin);
        v.setChanges(Json.write(changes));
        v.setReason(reason);
        v.setCreatedBy(users.getReferenceById(currentUser.id()));
        inputVersions.save(v);
        c.setCurrentInputVersion(next);
        c.setStatus(CupCaseStatus.EXTRACTED);
        c.setConfirmedBy(null);
        c.setConfirmedAt(null);
        c.setConfirmedInputVersion(null);
    }

    private CupDtos.CupInputs currentInputs(CupCase c) {
        return inputVersions.findByCupCaseIdAndVersionNo(c.getId(), c.getCurrentInputVersion())
                .map(v -> Json.read(v.getInputsJson(), CupDtos.CupInputs.class))
                .orElseThrow(() -> new BusinessRuleException("NOT_EXTRACTED", "Extract the inputs from the record first."));
    }

    /** Keeps server-owned fields (age, sex, sources) and only allows known markers and panel items. */
    private CupDtos.CupInputs normalise(CupDtos.CupInputs in, CupDtos.CupInputs before) {
        Set<String> markers = Set.copyOf(props.cup().ihcMarkers());
        Map<String, SourceRef> oldSources = new HashMap<>();
        nn(before.ihc()).forEach(i -> oldSources.put(i.marker(), i.source()));
        Map<String, CupDtos.IhcInput> ihc = new LinkedHashMap<>();
        for (CupDtos.IhcInput i : nn(in.ihc())) {
            if (!markers.contains(i.marker())) {
                throw new BusinessRuleException("UNKNOWN_MARKER", "Unknown IHC marker: " + i.marker(), "inputs.ihc");
            }
            ihc.put(i.marker(), new CupDtos.IhcInput(i.marker(), i.status(), i.source() != null ? i.source()
                    : SourceRef.manual("Corrected by doctor", clock.instant(), currentUser.get().fullName())));
        }
        return new CupDtos.CupInputs(before.age(), before.sex(), List.copyOf(ihc.values()),
                in.pathologyText(), before.pathologySource(), in.imagingText(), before.imagingSource(),
                only(in.genes(), props.cup().genes(), "genes"), only(in.cnvs(), props.cup().cnvs(), "cnvs"),
                only(in.fusions(), props.cup().fusions(), "fusions"), in.tmb(), in.msi(),
                only(in.signatures(), props.cup().signatures(), "signatures"), before.ngsSource());
    }

    private static List<String> only(List<String> values, List<String> allowed, String field) {
        List<String> out = nn(values).stream().distinct().toList();
        List<String> bad = out.stream().filter(v -> !allowed.contains(v)).toList();
        if (!bad.isEmpty()) {
            throw new BusinessRuleException("UNKNOWN_" + field.toUpperCase(Locale.ROOT), "Not on the panel: " + String.join(", ", bad), "inputs." + field);
        }
        return out;
    }

    /** Human-readable changes, e.g. "CK20: Pos -> Neg". */
    static List<String> diff(CupDtos.CupInputs a, CupDtos.CupInputs b) {
        List<String> out = new ArrayList<>();
        Map<String, IhcStatus> before = new LinkedHashMap<>();
        nn(a.ihc()).forEach(i -> before.put(i.marker(), i.status()));
        Map<String, IhcStatus> after = new LinkedHashMap<>();
        nn(b.ihc()).forEach(i -> after.put(i.marker(), i.status()));
        Set<String> markers = new LinkedHashSet<>(before.keySet());
        markers.addAll(after.keySet());
        for (String m : markers) {
            IhcStatus x = before.getOrDefault(m, IhcStatus.NOT_TESTED);
            IhcStatus y = after.getOrDefault(m, IhcStatus.NOT_TESTED);
            if (x != y) out.add(m + ": " + ihcLabel(x) + " -> " + ihcLabel(y));
        }
        if (!Objects.equals(a.pathologyText(), b.pathologyText())) out.add("Pathology text edited");
        if (!Objects.equals(a.imagingText(), b.imagingText())) out.add("Imaging text edited");
        listDiff("Gene", a.genes(), b.genes(), out);
        listDiff("CNV", a.cnvs(), b.cnvs(), out);
        listDiff("Fusion", a.fusions(), b.fusions(), out);
        listDiff("Signature", a.signatures(), b.signatures(), out);
        if (!Objects.equals(a.tmb(), b.tmb())) out.add("TMB: " + (a.tmb() == null ? "none" : a.tmb()) + " -> " + (b.tmb() == null ? "none" : b.tmb()));
        if (a.msi() != b.msi()) out.add("MSI: " + (a.msi() == null ? "none" : a.msi()) + " -> " + (b.msi() == null ? "none" : b.msi()));
        return out;
    }

    private static void listDiff(String label, List<String> a, List<String> b, List<String> out) {
        Set<String> x = new LinkedHashSet<>(nn(a));
        Set<String> y = new LinkedHashSet<>(nn(b));
        y.stream().filter(v -> !x.contains(v)).forEach(v -> out.add(label + " added: " + v));
        x.stream().filter(v -> !y.contains(v)).forEach(v -> out.add(label + " removed: " + v));
    }

    private static String ihcLabel(IhcStatus s) {
        return switch (s) {
            case POS -> "Pos";
            case NEG -> "Neg";
            case NOT_TESTED -> "Not tested";
        };
    }

    private CupDtos.CaseInputs inputsView(CupCase c) {
        CupDtos.CupInputs in = currentInputs(c);
        List<String> missing = new ArrayList<>();
        List<String> warnings = new ArrayList<>();
        if (nn(in.ihc()).stream().allMatch(i -> i.status() == IhcStatus.NOT_TESTED)) missing.add("IHC markers");
        if (in.imagingText() == null || in.imagingText().isBlank()) missing.add("PET-CT report");
        if (!in.hasNgs()) warnings.add("NGS not in yet. Stage 1 only; re-run when NGS arrives.");
        String masked = SiteMasker.mask(join(in.pathologyText(), in.imagingText()));
        if (masked != null && masked.contains(SiteMasker.MASK)) {
            warnings.add("Sentences naming a suspected primary are hidden from the AI so it reads the findings, not the guess.");
        }
        List<CupDtos.InputVersionView> history = inputVersions.findHistory(c.getId()).stream().map(v ->
                new CupDtos.InputVersionView(v.getVersionNo(), v.getOrigin().name(),
                        v.getChanges() == null ? List.of() : Json.read(v.getChanges(), new com.fasterxml.jackson.core.type.TypeReference<List<String>>() { }),
                        v.getReason(), v.getCreatedBy().getFullName(), v.getCreatedAt())).toList();
        boolean confirmed = c.getConfirmedInputVersion() != null && c.getConfirmedInputVersion() == c.getCurrentInputVersion();
        return new CupDtos.CaseInputs(c.getId(), c.getVersion(), c.getStatus().name(), c.getCurrentInputVersion(), confirmed,
                c.getConfirmedBy() == null ? null : c.getConfirmedBy().getFullName(), c.getConfirmedAt(), in, missing, warnings,
                in.hasNgs() ? 2 : 1, c.isOutOfDate(), c.isStage2RerunOffered(), history);
    }

    private CupDtos.PredictionView view(CupPrediction pr, Patient p, Set<Long> signed) {
        List<CupDtos.SiteProbability> top3 = pr.getTop3().stream().map(s ->
                new CupDtos.SiteProbability(s.site().name(), s.site().label(), s.probability(), pct(s.probability()))).toList();
        List<String> removed = CancerSite.modelSites().stream().filter(s -> s.impossibleFor(p.getSex()))
                .map(s -> s.label() + " (not possible for " + p.getSex().label().toLowerCase(Locale.ROOT) + " patient)").toList();
        String uncertainty = pr.getSiteSet().isEmpty()
                ? "The AI is unsure: no small set of sites covers 90%. Refer to the tumour board."
                : pr.isLowConfidence() ? "The AI is unsure: the top site is below " + pct(props.cup().lowConfidenceThreshold()) + "%."
                : "There is a 90% chance the primary is one of: "
                + pr.getSiteSet().stream().map(s -> CancerSite.valueOf(s).label()).collect(Collectors.joining(", ")) + ".";
        CupDtos.ModelPart m1 = new CupDtos.ModelPart("Model 1", true, name(pr.getModel1Site()), label(pr.getModel1Site()),
                pr.getModel1Probability(), pr.getModel1Weight(), "Masked pathology and imaging text, IHC, age and sex");
        CupDtos.ModelPart m2 = new CupDtos.ModelPart("Model 2", pr.isModel2Ran(), name(pr.getModel2Site()), label(pr.getModel2Site()),
                pr.getModel2Probability(), pr.getModel2Weight(), pr.isModel2Ran() ? "NGS panel: genes, CNVs, fusions, TMB, MSI, signatures"
                : "Did not run: NGS not available (Stage 1)");
        CupDtos.CupInputs in = inputVersions.findByCupCaseIdAndVersionNo(pr.getCupCase().getId(), pr.getInputVersion())
                .map(v -> Json.read(v.getInputsJson(), CupDtos.CupInputs.class)).orElse(null);
        List<SourceRef> sources = new ArrayList<>();
        if (in != null) {
            Optional.ofNullable(in.pathologySource()).ifPresent(sources::add);
            Optional.ofNullable(in.imagingSource()).ifPresent(sources::add);
            if (pr.getStage() == 2) Optional.ofNullable(in.ngsSource()).ifPresent(sources::add);
        }
        return new CupDtos.PredictionView(pr.getId(), pr.getCupCase().getId(), pr.getStage(), pr.getModelVersion(), pr.isDemo(),
                pr.getInputVersion(), top3, pr.getSiteSet(), pr.getSiteSet().isEmpty(), m1, m2, pr.getAgreement().name(),
                agreementText(pr), pr.isLowConfidence(), uncertainty, removed, pr.getMaskedText(), pr.getRunBy().getFullName(),
                pr.getCreatedAt(), pr.getLatencyMs(), sources, signed.contains(pr.getId()));
    }

    private static String agreementText(CupPrediction pr) {
        return switch (pr.getAgreement()) {
            case AGREE -> "Both models agree.";
            case DISAGREE -> "Models disagree: Model 1 says " + label(pr.getModel1Site()) + ", Model 2 says " + label(pr.getModel2Site()) + ".";
            case MODEL1_ONLY -> "Model 1 only (no NGS yet).";
        };
    }

    private CupDtos.DecisionView decisionView(ReviewDecision d, boolean active) {
        return new CupDtos.DecisionView(d.getId(), d.getChoice().name(), name(d.getSite()), label(d.getSite()), d.getNextStep(),
                d.getStage(), d.getModelVersion(), d.getSignedBy().getFullName(), d.getSignedAt(),
                d.getSupersedes() == null ? null : d.getSupersedes().getId(), d.getReason(), active);
    }

    private CupCase currentCase(Long patientId) {
        return cases.findFirstByPatientIdOrderByCreatedAtDesc(patientId)
                .orElseThrow(() -> new NotFoundException("CUP case for patient", patientId));
    }

    private static void requireVersion(CupCase c, Long version) {
        if (!Objects.equals(c.getVersion(), version)) {
            throw ConflictException.stale("CUP case");
        }
    }

    private Patient patient(Long id) {
        return patients.findById(id).orElseThrow(() -> new NotFoundException("Patient", id));
    }

    private ZoneId zone() {
        return clock.getZone();
    }

    private static int pct(double p) {
        return (int) Math.round(p * 100);
    }

    private static String name(CancerSite s) {
        return s == null ? null : s.name();
    }

    private static String label(CancerSite s) {
        return s == null ? null : s.label();
    }

    private static <T> List<T> nn(List<T> l) {
        return l == null ? List.of() : l;
    }

    private static String join(String a, String b) {
        if (a == null || a.isBlank()) return b;
        if (b == null || b.isBlank()) return a;
        return a.strip() + "\n" + b.strip();
    }

    private static String firstSentence(String text) {
        String s = text.strip().split("(?<=[.!?])\\s+", 2)[0];
        return s.length() > 200 ? s.substring(0, 197) + "..." : s;
    }
}
