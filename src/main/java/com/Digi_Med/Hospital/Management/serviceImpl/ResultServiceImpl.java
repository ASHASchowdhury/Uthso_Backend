package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.ForbiddenOperationException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NotificationService;
import com.Digi_Med.Hospital.Management.services.ResultService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ResultServiceImpl implements ResultService {

    static final Duration UNDO_WINDOW = Duration.ofSeconds(10);

    private final LabResultRepository labs;
    private final ImagingReportRepository imaging;
    private final PathologyReportRepository pathology;
    private final NgsReportRepository ngs;
    private final PatientRepository patients;
    private final UserRepository users;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final NotificationService notifications;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final AppProperties props;
    private final Clock clock;

    // ------------------------------------------------------------------ acknowledge / sign

    @Override
    @Transactional
    public RecordDtos.LabView acknowledge(Long labResultId) {
        LabResult l = lab(labResultId);
        if (!l.isCritical()) {
            throw new BusinessRuleException("NOT_CRITICAL", "Only critical results are acknowledged. Sign this result instead.");
        }
        if (l.getAcknowledgedAt() != null) {
            throw new ConflictException("ALREADY_ACKNOWLEDGED", "Already acknowledged by " + l.getAcknowledgedBy().getFullName() + ".");
        }
        Instant now = clock.instant();
        User me = users.getReferenceById(currentUser.id());
        l.setAcknowledgedBy(me);
        l.setAcknowledgedAt(now);
        // acknowledging a critical value also counts as reviewing it
        if (l.getReviewedAt() == null) {
            l.setReviewedBy(me);
            l.setReviewedAt(now);
        }
        audit.record("ACKNOWLEDGE", "LabResult", l.getId(), l.getPatient().getId(),
                l.getTestName() + " " + l.getValueText() + " " + nz(l.getUnit()));
        return RecordMapper.lab(l);
    }

    @Override
    @Transactional
    public RecordDtos.LabView undoAcknowledge(Long labResultId) {
        LabResult l = lab(labResultId);
        if (l.getAcknowledgedAt() == null) {
            throw new ConflictException("NOT_ACKNOWLEDGED", "This result is not acknowledged.");
        }
        if (!l.getAcknowledgedBy().getId().equals(currentUser.id())) {
            throw new ForbiddenOperationException("Only the doctor who acknowledged can undo.");
        }
        if (Duration.between(l.getAcknowledgedAt(), clock.instant()).compareTo(UNDO_WINDOW) > 0) {
            throw new ConflictException("UNDO_EXPIRED", "Undo is only possible within 10 seconds.");
        }
        boolean reviewedByAck = l.getReviewedAt() != null && l.getReviewedAt().equals(l.getAcknowledgedAt());
        l.setAcknowledgedBy(null);
        l.setAcknowledgedAt(null);
        if (reviewedByAck) {
            l.setReviewedBy(null);
            l.setReviewedAt(null);
        }
        audit.record("UNDO_ACKNOWLEDGE", "LabResult", l.getId(), l.getPatient().getId(), null);
        return RecordMapper.lab(l);
    }

    @Override
    @Transactional
    public void sign(String kind, Long resultId) {
        ResultRecord r = switch (kind.toLowerCase()) {
            case "lab" -> lab(resultId);
            case "pathology" -> pathology.findById(resultId).orElseThrow(() -> new NotFoundException("Pathology report", resultId));
            case "imaging" -> imaging.findById(resultId).orElseThrow(() -> new NotFoundException("Imaging report", resultId));
            case "ngs" -> ngs.findById(resultId).orElseThrow(() -> new NotFoundException("NGS report", resultId));
            default -> throw new IllegalArgumentException("Unknown result kind: " + kind);
        };
        if (r instanceof LabResult l && l.isUnacknowledgedCritical()) {
            throw new BusinessRuleException("ACKNOWLEDGE_FIRST", "Acknowledge the critical value first.");
        }
        if (r.getReviewedAt() != null) {
            throw new ConflictException("ALREADY_SIGNED", "Already signed by " + r.getReviewedBy().getFullName() + ".");
        }
        r.setReviewedBy(users.getReferenceById(currentUser.id()));
        r.setReviewedAt(clock.instant());
        audit.record("SIGN", r.getClass().getSimpleName(), resultId, r.getPatient().getId(), "reviewed");
    }

    // ------------------------------------------------------------------ ingestion

    @Override
    @Transactional
    public RecordDtos.CreatedRef addLab(Long patientId, RecordDtos.LabResultRequest r) {
        Patient p = patient(patientId);
        LabResult l = new LabResult();
        l.setPatient(p);
        l.setTestName(r.testName().trim());
        l.setPanel(r.panel());
        l.setValueText(r.valueText().trim());
        l.setValueNumeric(r.valueNumeric());
        l.setUnit(r.unit());
        l.setRangeLow(r.rangeLow());
        l.setRangeHigh(r.rangeHigh());
        l.setRangeText(r.rangeText());
        l.setFlag(flag(r.valueNumeric(), r.rangeLow(), r.rangeHigh()));
        l.setCritical(r.critical());
        l.setReportedAt(r.reportedAt() == null ? clock.instant() : r.reportedAt());
        l.setSource(r.source() == null ? "DigiMed laboratory" : r.source());
        labs.save(l);
        audit.record("CREATE", "LabResult", l.getId(), patientId, l.getTestName() + (l.isCritical() ? " CRITICAL" : ""));
        if (l.isCritical()) {
            notifications.notify(p.getLeadDoctor().getUser(), Notification.Type.CRITICAL_RESULT, patientId,
                    "Critical result for %s (%s): %s %s %s. Acknowledge within 1 hour.".formatted(p.getFullName(), p.getMrn(),
                            l.getTestName(), l.getValueText(), nz(l.getUnit())),
                    "/patients/" + patientId + "/results");
        }
        return new RecordDtos.CreatedRef(l.getId());
    }

    @Override
    @Transactional
    public RecordDtos.CreatedRef addImaging(Long patientId, RecordDtos.ImagingRequest r) {
        ImagingReport i = new ImagingReport();
        i.setPatient(patient(patientId));
        i.setModality(r.modality());
        i.setTitle(r.title().trim());
        i.setReportText(r.reportText());
        i.setImpression(r.impression());
        i.setAuthorName(r.authorName());
        i.setOutsideReport(r.outsideReport());
        i.setReportedAt(r.reportedAt() == null ? clock.instant() : r.reportedAt());
        i.setSource(r.source() == null ? (r.outsideReport() ? "Outside report" : "DigiMed radiology") : r.source());
        imaging.save(i);
        audit.record("CREATE", "ImagingReport", i.getId(), patientId, i.getModality() + " " + i.getTitle());
        return new RecordDtos.CreatedRef(i.getId());
    }

    @Override
    @Transactional
    public RecordDtos.CreatedRef addPathology(Long patientId, RecordDtos.PathologyRequest r) {
        PathologyReport pr = new PathologyReport();
        pr.setPatient(patient(patientId));
        pr.setTitle(r.title().trim());
        pr.setSpecimen(r.specimen());
        pr.setDiagnosisText(r.diagnosisText());
        pr.setReportText(r.reportText());
        pr.setPathologistName(r.pathologistName());
        pr.setReportedAt(r.reportedAt() == null ? clock.instant() : r.reportedAt());
        pr.setSource(r.source() == null ? "DigiMed pathology" : r.source());
        Map<String, IhcStatus> ihc = r.ihc() == null ? Map.of() : r.ihc();
        Set<String> known = Set.copyOf(props.cup().ihcMarkers());
        for (String marker : props.cup().ihcMarkers()) {
            pr.addIhc(marker, ihc.getOrDefault(marker, IhcStatus.NOT_TESTED));
        }
        List<String> unknown = new ArrayList<>(ihc.keySet().stream().filter(k -> !known.contains(k)).toList());
        if (!unknown.isEmpty()) {
            throw new BusinessRuleException("UNKNOWN_MARKER", "Unknown IHC marker(s): " + String.join(", ", unknown), "ihc");
        }
        pathology.save(pr);
        audit.record("CREATE", "PathologyReport", pr.getId(), patientId, pr.getTitle());
        return new RecordDtos.CreatedRef(pr.getId());
    }

    @Override
    @Transactional
    public RecordDtos.CreatedRef addNgs(Long patientId, RecordDtos.NgsRequest r) {
        Patient p = patient(patientId);
        NgsReport n = new NgsReport();
        n.setPatient(p);
        n.setLabName(r.labName());
        n.setGenes(r.genes() == null ? new ArrayList<>() : new ArrayList<>(r.genes()));
        n.setCnvs(r.cnvs() == null ? new ArrayList<>() : new ArrayList<>(r.cnvs()));
        n.setFusions(r.fusions() == null ? new ArrayList<>() : new ArrayList<>(r.fusions()));
        n.setTmb(r.tmb());
        n.setMsi(r.msi());
        n.setSignatures(r.signatures() == null ? null : new ArrayList<>(r.signatures()));
        n.setDocumentId(r.documentId());
        n.setReportedAt(r.reportedAt() == null ? clock.instant() : r.reportedAt());
        n.setSource(r.source() == null ? (r.labName() == null ? "NGS laboratory" : r.labName()) : r.source());
        ngs.save(n);
        audit.record("CREATE", "NgsReport", n.getId(), patientId, null);
        offerStage2Rerun(p);
        return new RecordDtos.CreatedRef(n.getId());
    }

    /** NGS arrived for a case whose latest AI result is Stage 1: tell the lead doctor and offer a Stage 2 re-run. */
    private void offerStage2Rerun(Patient p) {
        cupCases.findFirstByPatientIdOrderByCreatedAtDesc(p.getId()).ifPresent(c -> predictions
                .findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId())
                .filter(pr -> pr.getStage() == 1)
                .ifPresent(pr -> {
                    c.setStage2RerunOffered(true);
                    User lead = p.getLeadDoctor().getUser();
                    String msg = "NGS has arrived for %s (%s). The CUP result is Stage 1 only: re-run for Stage 2."
                            .formatted(p.getFullName(), p.getMrn());
                    notifications.notify(lead, Notification.Type.NGS_ARRIVED, p.getId(), msg, "/ask/" + p.getId());
                    notifications.createTask(lead, p, "Re-run CUP origin analysis with NGS (Stage 2)", Task.Source.AI,
                            "cup-case:" + c.getId(), null);
                    audit.record("OFFER_STAGE2", "CupCase", c.getId(), p.getId(), null);
                }));
    }

    static LabResult.Flag flag(Double value, Double low, Double high) {
        if (value == null) {
            return LabResult.Flag.NORMAL;
        }
        if (high != null && value > high) {
            return LabResult.Flag.H;
        }
        if (low != null && value < low) {
            return LabResult.Flag.L;
        }
        return LabResult.Flag.NORMAL;
    }

    private LabResult lab(Long id) {
        return labs.findById(id).orElseThrow(() -> new NotFoundException("Lab result", id));
    }

    private Patient patient(Long id) {
        return patients.findById(id).orElseThrow(() -> new NotFoundException("Patient", id));
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }
}
