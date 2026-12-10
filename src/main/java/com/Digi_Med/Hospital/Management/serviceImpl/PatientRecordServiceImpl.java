package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.PatientRecordService;
import com.Digi_Med.Hospital.Management.util.Masking;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class PatientRecordServiceImpl implements PatientRecordService {

    private static final int KEY_RESULTS = 8;

    private final PatientRepository patients;
    private final LabResultRepository labs;
    private final ImagingReportRepository imaging;
    private final PathologyReportRepository pathology;
    private final NgsReportRepository ngs;
    private final NoteRepository notes;
    private final ProblemRepository problems;
    private final MedicationRepository medications;
    private final ClinicalOrderRepository orders;
    private final VitalSignRepository vitals;
    private final UserRepository users;
    private final PatientDocumentRepository documents;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final CupReadinessCalculator readiness;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    // ------------------------------------------------------------------ summary

    @Override
    @Transactional(readOnly = true)
    public RecordDtos.Summary summary(Long patientId) {
        Patient p = load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "summary");
        boolean clinical = currentUser.isClinical();
        int age = p.ageOn(LocalDate.now(clock));
        var header = new RecordDtos.Header(p.getId(), p.getInitials(), p.getFullName(), p.getNameBn(), age, p.getSex().label(),
                p.getDateOfBirth(), p.getMrn(), p.isCup());
        boolean allergiesRecorded = p.getAllergies() != null && !p.getAllergies().isBlank();
        var safety = new RecordDtos.Safety(allergiesRecorded ? p.getAllergies() : "Not recorded", allergiesRecorded,
                clinical ? p.getEcog() : null, p.getBloodGroup(), p.getLeadDoctor().getId(), p.getLeadDoctor().getFullName(),
                clinical ? p.getMobile() : Masking.lastFour(p.getMobile()));
        if (!clinical) {
            return new RecordDtos.Summary(header, safety, false, null, null, null, null, null, null);
        }

        Optional<CupCase> cupCase = p.isCup() ? cupCases.findFirstByPatientIdOrderByCreatedAtDesc(patientId) : Optional.empty();
        var diagnosis = new RecordDtos.Diagnosis(p.getDiagnosis() == null ? "Diagnosis not recorded" : p.getDiagnosis(),
                p.getDiagnosisDetail(), p.getStage(), statusTag(p, cupCase));

        List<LabResult> allLabs = labs.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .filter(l -> !l.isEnteredInError()).toList();
        List<RecordDtos.KeyResult> keyResults = latestPerTest(allLabs).stream()
                .sorted(Comparator.comparing((LabResult l) -> !l.isCritical())
                        .thenComparing(l -> l.getFlag() == LabResult.Flag.NORMAL)
                        .thenComparing(LabResult::getReportedAt, Comparator.reverseOrder()))
                .limit(KEY_RESULTS).map(RecordMapper::key).toList();

        List<Medication> meds = medications.findByPatientIdOrderByActiveDescCreatedAtAsc(patientId);
        List<RecordDtos.ProblemView> problemViews = problems.findByPatientIdOrderByActiveDescCreatedAtAsc(patientId).stream()
                .filter(Problem::isActive).map(pr -> RecordMapper.problem(pr, meds)).toList();
        List<RecordDtos.NoteView> latestNotes = notes.findSignedForPatient(patientId).stream().limit(3)
                .map(RecordMapper::note).toList();

        return new RecordDtos.Summary(header, safety, true, diagnosis, pathway(p, cupCase),
                p.isCup() ? readiness.compute(patientId) : null, keyResults, problemViews, latestNotes);
    }

    private RecordDtos.Tag statusTag(Patient p, Optional<CupCase> cupCase) {
        if (!p.isCup()) {
            return p.getCurrentStep() == null ? null : new RecordDtos.Tag(p.getCurrentStep(), "teal");
        }
        if (cupCase.isEmpty()) {
            return new RecordDtos.Tag("Work-up in progress", "gold");
        }
        CupCase c = cupCase.get();
        if (c.isOutOfDate()) {
            return new RecordDtos.Tag("Out of date: re-run", "gold");
        }
        return switch (c.getStatus()) {
            case EXTRACTED -> new RecordDtos.Tag("Data check waiting", "gold");
            case CONFIRMED -> new RecordDtos.Tag("Data checked · ready to run", "teal");
            case RUN -> new RecordDtos.Tag("AI result ready · decision pending", "teal");
            case DECIDED -> new RecordDtos.Tag("Primary decided" + decisions.findActive(c.getId())
                    .map(d -> d.getSite() == null ? "" : ": " + d.getSite().label()).orElse(""), "moss");
            case BOARD -> new RecordDtos.Tag("Sent to tumour board", "gold");
        };
    }

    /** Care pathway; each step links to the document behind it. */
    private List<RecordDtos.PathwayStep> pathway(Patient p, Optional<CupCase> cupCase) {
        List<Object[]> steps = new ArrayList<>();
        Optional<PatientDocument> referral = documents.findByPatientIdOrderByCreatedAtDesc(p.getId()).stream()
                .filter(d -> d.getType() == PatientDocument.Type.REFERRAL && !d.isEnteredInError()).findFirst();
        steps.add(new Object[]{"referral", "Referral", p.getCreatedAt(), referral.map(d ->
                new SourceRef("DOCUMENT", d.getId(), d.getTitle(), d.getCreatedAt(), d.getSource())).orElse(null)});

        List<PathologyReport> paths = pathology.findByPatientIdOrderByReportedAtDesc(p.getId()).stream()
                .filter(r -> !r.isEnteredInError()).toList();
        PathologyReport firstPath = paths.isEmpty() ? null : paths.get(paths.size() - 1);
        steps.add(new Object[]{"biopsy", firstPath == null ? "Biopsy" : firstPath.getTitle(),
                firstPath == null ? null : firstPath.getReportedAt(),
                firstPath == null ? null : CupReadinessCalculator.Sources.of(firstPath)});

        if (p.isCup()) {
            Optional<ImagingReport> pet = readiness.latestPetCt(p.getId());
            steps.add(new Object[]{"petct", "PET-CT", pet.map(ImagingReport::getReportedAt).orElse(null),
                    pet.map(CupReadinessCalculator.Sources::of).orElse(null)});
            Optional<NgsReport> n = readiness.latestNgs(p.getId());
            steps.add(new Object[]{"ngs", "NGS", n.map(NgsReport::getReportedAt).orElse(null),
                    n.map(CupReadinessCalculator.Sources::of).orElse(null)});
            Optional<CupPrediction> pred = cupCase.flatMap(c -> predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId()));
            steps.add(new Object[]{"ai", "AI analysis", pred.map(CupPrediction::getCreatedAt).orElse(null),
                    pred.map(pr -> new SourceRef("AI_RESULT", pr.getCupCase().getId(), "CUP origin analysis " + pr.getModelVersion(),
                            pr.getCreatedAt(), pr.getRunBy().getFullName())).orElse(null)});
            Optional<ReviewDecision> dec = cupCase.flatMap(c -> decisions.findActive(c.getId()));
            steps.add(new Object[]{"decide", "Decide primary", dec.map(ReviewDecision::getSignedAt).orElse(null),
                    dec.map(d -> new SourceRef("AI_RESULT", d.getCupCase().getId(), "Signed decision", d.getSignedAt(),
                            d.getSignedBy().getFullName())).orElse(null)});
        } else {
            Optional<ImagingReport> staging = imaging.findByPatientIdOrderByReportedAtDesc(p.getId()).stream()
                    .filter(r -> !r.isEnteredInError()).reduce((a, b) -> b);
            steps.add(new Object[]{"staging", "Staging imaging", staging.map(ImagingReport::getReportedAt).orElse(null),
                    staging.map(CupReadinessCalculator.Sources::of).orElse(null)});
        }
        boolean treating = p.getCarePhase() == Patient.CarePhase.TREATMENT || p.getCarePhase() == Patient.CarePhase.FOLLOW_UP;
        steps.add(new Object[]{"treatment", "Treatment plan", treating ? p.getUpdatedAt() : null, null});
        if (!p.isCup()) {
            steps.add(new Object[]{"followup", "Follow-up",
                    p.getCarePhase() == Patient.CarePhase.FOLLOW_UP ? p.getUpdatedAt() : null, null});
        }

        List<RecordDtos.PathwayStep> out = new ArrayList<>();
        boolean nowAssigned = false;
        for (Object[] s : steps) {
            Instant date = (Instant) s[2];
            String state;
            if (date != null) {
                state = "DONE";
            } else if (!nowAssigned && !"ngs".equals(s[0])) { // NGS is optional; it never blocks "now"
                state = "NOW";
                nowAssigned = true;
            } else {
                state = "NEXT";
            }
            out.add(new RecordDtos.PathwayStep((String) s[0], (String) s[1], date, state, (SourceRef) s[3]));
        }
        return out;
    }

    private static List<LabResult> latestPerTest(List<LabResult> newestFirst) {
        Map<String, LabResult> latest = new LinkedHashMap<>();
        for (LabResult l : newestFirst) {
            latest.putIfAbsent(l.getTestName().toLowerCase(Locale.ROOT), l);
        }
        return new ArrayList<>(latest.values());
    }

    // ------------------------------------------------------------------ tabs

    @Override
    @Transactional(readOnly = true)
    public RecordDtos.ResultsTab results(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "results");
        List<RecordDtos.LabView> labViews = labs.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .sorted(Comparator.comparing((LabResult l) -> !(l.isCritical() && l.getAcknowledgedAt() == null))
                        .thenComparing(LabResult::getReportedAt, Comparator.reverseOrder()))
                .map(RecordMapper::lab).toList();
        List<RecordDtos.ReportSummary> reports = Stream.of(
                        pathology.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(r -> new RecordDtos.ReportSummary(
                                "PATHOLOGY", r.getId(), r.getTitle(), r.getReportedAt(), r.getSource(), r.isReviewed(),
                                RecordMapper.name(r.getReviewedBy()), r.isEnteredInError())),
                        imaging.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(r -> new RecordDtos.ReportSummary(
                                "IMAGING", r.getId(), r.getTitle(), r.getReportedAt(), r.getSource(), r.isReviewed(),
                                RecordMapper.name(r.getReviewedBy()), r.isEnteredInError())),
                        ngs.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(r -> new RecordDtos.ReportSummary(
                                "NGS", r.getId(), "NGS panel", r.getReportedAt(), r.getSource(), r.isReviewed(),
                                RecordMapper.name(r.getReviewedBy()), r.isEnteredInError())))
                .flatMap(s -> s)
                .sorted(Comparator.comparing(RecordDtos.ReportSummary::reportedAt).reversed())
                .toList();
        int unreviewed = (int) (labViews.stream().filter(l -> !l.reviewed() && !l.enteredInError()).count()
                + reports.stream().filter(r -> !r.reviewed() && !r.enteredInError()).count());
        return new RecordDtos.ResultsTab(labViews, reports, unreviewed);
    }

    @Override
    @Transactional(readOnly = true)
    public RecordDtos.LabTrend labTrend(Long patientId, String testName) {
        load(patientId);
        List<LabResult> series = labs.findByPatientIdAndTestNameIgnoreCaseOrderByReportedAtAsc(patientId, testName).stream()
                .filter(l -> !l.isEnteredInError()).toList();
        if (series.isEmpty()) {
            throw new NotFoundException("Lab test for patient", testName);
        }
        audit.recordView("LabTrend", testName, patientId, null);
        LabResult last = series.get(series.size() - 1);
        return new RecordDtos.LabTrend(last.getTestName(), last.getUnit(), RecordMapper.range(last), series.stream()
                .map(l -> new RecordDtos.TrendPoint(l.getId(), l.getReportedAt(), l.getValueText(), l.getValueNumeric(),
                        RecordMapper.flagLetter(l), l.isCritical())).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordDtos.ImagingView> imaging(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "imaging");
        return imaging.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(RecordMapper::imaging).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordDtos.PathologyView> pathology(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "pathology");
        return pathology.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(RecordMapper::pathology).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordDtos.NgsView> ngs(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "ngs");
        return ngs.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(RecordMapper::ngs).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public RecordDtos.TreatmentTab treatment(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "treatment");
        List<Medication> meds = medications.findByPatientIdOrderByActiveDescCreatedAtAsc(patientId);
        return new RecordDtos.TreatmentTab(
                problems.findByPatientIdOrderByActiveDescCreatedAtAsc(patientId).stream().map(pr -> RecordMapper.problem(pr, meds)).toList(),
                meds.stream().filter(m -> m.getProblem() == null).map(RecordMapper::med).toList(),
                orders.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(RecordMapper::order).toList(),
                notes.findSignedForPatient(patientId).stream()
                        .filter(n -> n.getType() == Note.Type.BOARD_OUTCOME || n.getType() == Note.Type.CUP_DECISION)
                        .map(RecordMapper::note).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordDtos.NoteView> notes(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "notes");
        Long me = currentUser.id();
        // drafts are private to their author until signed
        return notes.findForPatient(patientId).stream()
                .filter(n -> n.getStatus() != Note.Status.DRAFT || n.getAuthor().getId().equals(me))
                .map(RecordMapper::note).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<RecordDtos.VitalsView> vitals(Long patientId) {
        load(patientId);
        audit.recordView("PatientRecord", patientId, patientId, "vitals");
        return vitals.findByPatientIdOrderByRecordedAtDesc(patientId).stream().map(RecordMapper::vitals).toList();
    }

    // ------------------------------------------------------------------ writes

    @Override
    @Transactional
    public RecordDtos.VitalsView recordVitals(Long patientId, RecordDtos.VitalsRequest r) {
        Patient p = load(patientId);
        if (Stream.of(r.systolic(), r.diastolic(), r.pulse(), r.respiratoryRate(), r.temperatureC(), r.spo2(), r.weightKg())
                .allMatch(Objects::isNull)) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Enter at least one vital sign");
        }
        VitalSign v = new VitalSign();
        v.setPatient(p);
        v.setRecordedBy(me());
        v.setRecordedAt(clock.instant());
        v.setSystolic(r.systolic());
        v.setDiastolic(r.diastolic());
        v.setPulse(r.pulse());
        v.setRespiratoryRate(r.respiratoryRate());
        v.setTemperatureC(r.temperatureC());
        v.setSpo2(r.spo2());
        v.setWeightKg(r.weightKg());
        vitals.save(v);
        audit.record("CREATE", "VitalSign", v.getId(), patientId, null);
        return RecordMapper.vitals(v);
    }

    @Override
    @Transactional
    public RecordDtos.OrderView placeOrder(Long patientId, RecordDtos.OrderRequest r) {
        Patient p = load(patientId);
        ClinicalOrder o = new ClinicalOrder();
        o.setPatient(p);
        o.setTest(r.test().trim());
        o.setUrgency(r.urgency());
        o.setReason(r.reason());
        o.setOrderedBy(me());
        orders.save(o);
        audit.record("CREATE", "ClinicalOrder", o.getId(), patientId, r.test() + " (" + r.urgency() + ")");
        return RecordMapper.order(o);
    }

    @Override
    @Transactional
    public RecordDtos.ProblemView addProblem(Long patientId, RecordDtos.ProblemRequest r) {
        Patient p = load(patientId);
        Problem pr = new Problem();
        pr.setPatient(p);
        pr.setName(r.name().trim());
        pr.setOnsetDate(r.onsetDate());
        pr.setRecordedById(currentUser.id());
        problems.save(pr);
        audit.record("CREATE", "Problem", pr.getId(), patientId, pr.getName());
        return RecordMapper.problem(pr, List.of());
    }

    @Override
    @Transactional
    public RecordDtos.MedicationView addMedication(Long patientId, RecordDtos.MedicationRequest r) {
        Patient p = load(patientId);
        Medication m = new Medication();
        m.setPatient(p);
        if (r.problemId() != null) {
            Problem pr = problems.findById(r.problemId())
                    .filter(x -> x.getPatient().getId().equals(patientId))
                    .orElseThrow(() -> new BusinessRuleException("VALIDATION_FAILED", "Problem not on this patient's list", "problemId"));
            m.setProblem(pr);
        }
        m.setName(r.name().trim());
        m.setDose(r.dose());
        m.setFrequency(r.frequency());
        m.setRoute(r.route());
        m.setStartDate(r.startDate() == null ? LocalDate.now(clock) : r.startDate());
        m.setPrescribedById(currentUser.id());
        medications.save(m);
        audit.record("CREATE", "Medication", m.getId(), patientId, m.getName() + " " + Objects.toString(m.getDose(), ""));
        return RecordMapper.med(m);
    }

    @Override
    @Transactional
    public void stopMedication(Long medicationId) {
        Medication m = medications.findById(medicationId).orElseThrow(() -> new NotFoundException("Medication", medicationId));
        m.setActive(false);
        audit.record("STOP", "Medication", medicationId, m.getPatient().getId(), m.getName());
    }

    private User me() {
        return users.getReferenceById(currentUser.id());
    }

    private Patient load(Long id) {
        return patients.findById(id).orElseThrow(() -> new NotFoundException("Patient", id));
    }
}
