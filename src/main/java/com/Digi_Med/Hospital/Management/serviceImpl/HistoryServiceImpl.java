package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.HistoryDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.HistoryService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.TextStyle;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class HistoryServiceImpl implements HistoryService {

    static final Pattern CANCER_WORDS = Pattern.compile("(?i)\\b(cancer|carcinoma|tumou?r|malignan\\w*|leuk(a)?emia|lymphoma|melanoma|sarcoma)\\b");
    private static final Set<String> TYPES = Set.of("VISIT", "LAB", "IMAGING", "PATHOLOGY", "GENOMICS", "AI_RESULT", "DOCUMENT");
    private static final Map<String, String> TYPE_LABELS = Map.of("VISIT", "Visit", "LAB", "Lab", "IMAGING", "Imaging",
            "PATHOLOGY", "Pathology", "GENOMICS", "Genomics", "AI_RESULT", "AI result", "DOCUMENT", "Document");

    private final PatientRepository patients;
    private final NoteRepository notes;
    private final AppointmentRepository appointments;
    private final LabResultRepository labs;
    private final ImagingReportRepository imaging;
    private final PathologyReportRepository pathology;
    private final NgsReportRepository ngs;
    private final PatientDocumentRepository documents;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final BackgroundEntryRepository background;
    private final UserRepository users;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    // ------------------------------------------------------------------ timeline

    @Override
    @Transactional(readOnly = true)
    public HistoryDtos.Timeline timeline(Long patientId, String type, LocalDate from, LocalDate to) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient", patientId));
        String t = type == null || type.isBlank() || "ALL".equalsIgnoreCase(type) ? null : type.toUpperCase(Locale.ROOT);
        if (t != null && !TYPES.contains(t)) {
            throw new IllegalArgumentException("Unknown history type: " + type);
        }
        audit.recordView("PatientHistory", patientId, patientId, "type=" + (t == null ? "ALL" : t));
        ZoneId zone = clock.getZone();
        Instant fromI = from == null ? Instant.MIN : from.atStartOfDay(zone).toInstant();
        Instant toI = to == null ? Instant.MAX : to.plusDays(1).atStartOfDay(zone).toInstant();

        List<HistoryDtos.Entry> entries = new ArrayList<>();
        if (t == null || t.equals("VISIT")) entries.addAll(visits(patient));
        if (t == null || t.equals("LAB")) entries.addAll(labEntries(patientId));
        if (t == null || t.equals("IMAGING")) entries.addAll(imagingEntries(patientId));
        if (t == null || t.equals("PATHOLOGY")) entries.addAll(pathologyEntries(patientId));
        if (t == null || t.equals("GENOMICS")) entries.addAll(ngsEntries(patientId));
        if (t == null || t.equals("AI_RESULT")) entries.addAll(aiEntries(patientId));
        if (t == null || t.equals("DOCUMENT")) entries.addAll(documentEntries(patientId));

        List<HistoryDtos.Entry> filtered = entries.stream()
                .filter(e -> !e.date().isBefore(fromI) && e.date().isBefore(toI))
                .sorted(Comparator.comparing(HistoryDtos.Entry::date).reversed())
                .toList();
        return new HistoryDtos.Timeline(group(filtered, zone), filtered.size());
    }

    private List<HistoryDtos.MonthGroup> group(List<HistoryDtos.Entry> entries, ZoneId zone) {
        YearMonth cutoff = YearMonth.now(clock).minusMonths(11);
        Map<String, List<HistoryDtos.Entry>> byMonth = new LinkedHashMap<>();
        for (HistoryDtos.Entry e : entries) {
            YearMonth ym = YearMonth.from(e.date().atZone(zone));
            String label = ym.isBefore(cutoff) ? "EARLIER"
                    : ym.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH).toUpperCase(Locale.ROOT) + " " + ym.getYear();
            byMonth.computeIfAbsent(label, k -> new ArrayList<>()).add(e);
        }
        return byMonth.entrySet().stream().map(en -> new HistoryDtos.MonthGroup(en.getKey(), en.getValue())).toList();
    }

    private List<HistoryDtos.Entry> visits(Patient patient) {
        List<HistoryDtos.Entry> out = new ArrayList<>();
        for (Note n : notes.findForPatient(patient.getId())) {
            if (n.getStatus() == Note.Status.DRAFT) {
                continue;
            }
            out.add(entry("NOTE-" + n.getId(), "VISIT", n.getSignedAt() == null ? n.getCreatedAt() : n.getSignedAt(), n.getTitle(),
                    firstLine(n.getText()), n.getAuthor().getFullName() + (n.getAuthorSpecialty() == null ? "" : " · " + n.getAuthorSpecialty()),
                    null, false, n, null, null, RecordMapper.source(n), List.of(n.getId())));
        }
        for (Appointment a : appointments.findForPatient(patient.getId())) {
            if (a.getStatus() == Appointment.Status.SEEN) {
                out.add(new HistoryDtos.Entry("APPT-" + a.getId(), "VISIT", TYPE_LABELS.get("VISIT"), a.getStartAt(),
                        "Clinic visit · " + a.getVisitType().label(), a.getReason(), a.getDoctor().getFullName(), null,
                        false, false, null, null, null, new SourceRef("APPOINTMENT", a.getId(), "Clinic visit", a.getStartAt(),
                        a.getDoctor().getFullName()), List.of(a.getId())));
            }
        }
        return out;
    }

    /** Labs reported together in one panel become one entry. */
    private List<HistoryDtos.Entry> labEntries(Long patientId) {
        Map<String, List<LabResult>> groups = labs.findByPatientIdOrderByReportedAtDesc(patientId).stream()
                .collect(Collectors.groupingBy(l -> (l.getPanel() == null ? l.getTestName() : l.getPanel()) + "|" + l.getReportedAt(),
                        LinkedHashMap::new, Collectors.toList()));
        List<HistoryDtos.Entry> out = new ArrayList<>();
        for (List<LabResult> g : groups.values()) {
            LabResult first = g.get(0);
            String title = first.getPanel() == null ? first.getTestName() : first.getPanel();
            String detail = g.stream().map(l -> l.getTestName() + " " + l.getValueText() + (l.getUnit() == null ? "" : " " + l.getUnit())
                    + (RecordMapper.flagLetter(l) == null ? "" : " " + RecordMapper.flagLetter(l))
                    + (l.isCritical() ? " Critical" : "")).collect(Collectors.joining(" · "));
            boolean allError = g.stream().allMatch(ClinicalRecord::isEnteredInError);
            out.add(new HistoryDtos.Entry("LAB-" + first.getId(), "LAB", TYPE_LABELS.get("LAB"), first.getReportedAt(), title, detail,
                    null, first.getSource(), false, allError, allError ? first.getErrorReason() : null, null, null,
                    RecordMapper.source(first), g.stream().map(LabResult::getId).toList()));
        }
        return out;
    }

    private List<HistoryDtos.Entry> imagingEntries(Long patientId) {
        return imaging.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(r -> entry("IMAGING-" + r.getId(), "IMAGING",
                r.getReportedAt(), r.getTitle() + (r.isOutsideReport() ? " (outside report)" : ""),
                firstLine(r.getImpression() != null ? r.getImpression() : r.getReportText()), r.getAuthorName(), r.getSource(),
                r.isOutsideReport(), r, null, null, CupReadinessCalculator.Sources.of(r), List.of(r.getId()))).toList();
    }

    private List<HistoryDtos.Entry> pathologyEntries(Long patientId) {
        return pathology.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(r -> {
            String ihc = r.getIhcResults().stream().filter(i -> i.getResult() != IhcStatus.NOT_TESTED)
                    .map(i -> i.getMarker() + (i.getResult() == IhcStatus.POS ? "+" : "-")).collect(Collectors.joining(", "));
            String detail = ihc.isEmpty() ? firstLine(r.getDiagnosisText()) : "IHC: " + ihc;
            return entry("PATHOLOGY-" + r.getId(), "PATHOLOGY", r.getReportedAt(), r.getTitle(), detail, r.getPathologistName(),
                    r.getSource(), false, r, null, null, CupReadinessCalculator.Sources.of(r), List.of(r.getId()));
        }).toList();
    }

    private List<HistoryDtos.Entry> ngsEntries(Long patientId) {
        return ngs.findByPatientIdOrderByReportedAtDesc(patientId).stream().map(r -> {
            List<String> parts = new ArrayList<>();
            if (!r.getGenes().isEmpty()) parts.add(String.join(", ", r.getGenes()));
            if (r.getTmb() != null) parts.add("TMB " + r.getTmb() + " mut/Mb");
            if (r.getMsi() != null) parts.add(r.getMsi() == MsiStatus.MSS ? "MSS" : "MSI-high");
            return entry("NGS-" + r.getId(), "GENOMICS", r.getReportedAt(), "NGS panel", String.join(". ", parts) + ".",
                    r.getLabName(), r.getSource(), false, r, null, null, CupReadinessCalculator.Sources.of(r), List.of(r.getId()));
        }).toList();
    }

    /** AI results always show model version and whether the doctor has signed. */
    private List<HistoryDtos.Entry> aiEntries(Long patientId) {
        List<HistoryDtos.Entry> out = new ArrayList<>();
        for (CupCase c : cupCases.findByPatientIdOrderByCreatedAtAsc(patientId)) {
            List<ReviewDecision> caseDecisions = decisions.findForCase(c.getId());
            for (CupPrediction p : predictions.findByCupCaseIdOrderByCreatedAtAsc(c.getId())) {
                Optional<ReviewDecision> signed = caseDecisions.stream()
                        .filter(d -> d.getPrediction() != null && d.getPrediction().getId().equals(p.getId())).findFirst();
                SitePrediction top = p.top();
                String agreement = switch (p.getAgreement()) {
                    case AGREE -> "Both models agree.";
                    case DISAGREE -> "Models disagree.";
                    case MODEL1_ONLY -> "Model 1 only (no NGS).";
                };
                String status = signed.map(d -> "Signed by " + d.getSignedBy().getFullName()
                        + (d.getSite() == null ? ": sent to tumour board." : ": primary " + d.getSite().label() + "."))
                        .orElse("Awaiting doctor decision.");
                String detail = (top == null ? "No site" : top.site().label() + " " + Math.round(top.probability() * 100) + "%")
                        + ". " + agreement + " " + status;
                out.add(new HistoryDtos.Entry("AI-" + p.getId(), "AI_RESULT", TYPE_LABELS.get("AI_RESULT"), p.getCreatedAt(),
                        "CUP origin analysis " + p.getModelVersion() + " · Stage " + p.getStage(), detail,
                        "Run by " + p.getRunBy().getFullName(), null, false, false, null, p.getModelVersion(), signed.isPresent(),
                        new SourceRef("AI_RESULT", c.getId(), "CUP case " + c.getId(), p.getCreatedAt(), p.getRunBy().getFullName()),
                        List.of(p.getId())));
            }
        }
        return out;
    }

    private List<HistoryDtos.Entry> documentEntries(Long patientId) {
        return documents.findByPatientIdOrderByCreatedAtDesc(patientId).stream().map(d -> entry("DOC-" + d.getId(), "DOCUMENT",
                d.getDocumentDate() != null ? d.getDocumentDate().atStartOfDay(clock.getZone()).toInstant() : d.getCreatedAt(),
                d.getTitle(), d.isUploadedAtRegistration() ? "Uploaded at registration" : "Uploaded record",
                d.getUploadedBy().getFullName(), d.getSource(), true, d, null, null,
                new SourceRef("DOCUMENT", d.getId(), d.getTitle(), d.getCreatedAt(), d.getSource()), List.of(d.getId()))).toList();
    }

    private static HistoryDtos.Entry entry(String key, String type, Instant date, String title, String detail, String author,
                                           String source, boolean uploaded, ClinicalRecord rec, String modelVersion,
                                           Boolean signed, SourceRef open, List<Long> ids) {
        return new HistoryDtos.Entry(key, type, TYPE_LABELS.get(type), date, title, detail, author, source, uploaded,
                rec.isEnteredInError(), rec.getErrorReason(), modelVersion, signed, open, ids);
    }

    private static String firstLine(String text) {
        if (text == null) {
            return null;
        }
        String line = text.strip().split("\\R", 2)[0];
        return line.length() > 160 ? line.substring(0, 157) + "..." : line;
    }

    // ------------------------------------------------------------------ background

    @Override
    @Transactional(readOnly = true)
    public List<HistoryDtos.BackgroundSection> background(Long patientId) {
        patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient", patientId));
        audit.recordView("PatientBackground", patientId, patientId, null);
        Map<BackgroundEntry.Section, BackgroundEntry> existing = background.findByPatientId(patientId).stream()
                .collect(Collectors.toMap(BackgroundEntry::getSection, b -> b));
        return Arrays.stream(BackgroundEntry.Section.values()).map(s -> view(s, existing.get(s))).toList();
    }

    @Override
    @Transactional
    public HistoryDtos.BackgroundSection updateBackground(Long patientId, BackgroundEntry.Section section, String text) {
        Patient patient = patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient", patientId));
        BackgroundEntry entry = background.findByPatientIdAndSection(patientId, section).orElseGet(() -> {
            BackgroundEntry b = new BackgroundEntry();
            b.setPatient(patient);
            b.setSection(section);
            return b;
        });
        String before = entry.getText();
        entry.setText(text.strip());
        entry.setUpdatedBy(users.getReferenceById(currentUser.id()));
        background.save(entry);
        audit.record("UPDATE", "Background", section.name(), patientId, before == null ? "created" : "edited");
        return view(section, entry);
    }

    private static HistoryDtos.BackgroundSection view(BackgroundEntry.Section s, BackgroundEntry b) {
        String text = b == null ? null : b.getText();
        boolean highlight = s == BackgroundEntry.Section.FAMILY && text != null && CANCER_WORDS.matcher(text).find();
        return new HistoryDtos.BackgroundSection(s.name(), s.label(), text, highlight,
                b == null || b.getUpdatedBy() == null ? null : b.getUpdatedBy().getFullName(), b == null ? null : b.getUpdatedAt());
    }

    // ------------------------------------------------------------------ entered in error

    @Override
    @Transactional
    public void markEnteredInError(Long patientId, String type, Long entityId, String reason) {
        ClinicalRecord rec = switch (type.toUpperCase(Locale.ROOT)) {
            case "LAB" -> labs.findById(entityId).orElse(null);
            case "IMAGING" -> imaging.findById(entityId).orElse(null);
            case "PATHOLOGY" -> pathology.findById(entityId).orElse(null);
            case "GENOMICS", "NGS" -> ngs.findById(entityId).orElse(null);
            case "VISIT", "NOTE" -> notes.findById(entityId).orElse(null);
            case "DOCUMENT" -> documents.findById(entityId).orElse(null);
            case "AI_RESULT" -> throw new BusinessRuleException("AI_IMMUTABLE",
                    "AI results cannot be marked in error. Sign a new decision that supersedes it, with a reason.");
            default -> throw new IllegalArgumentException("Unknown history type: " + type);
        };
        if (rec == null || !rec.getPatient().getId().equals(patientId)) {
            throw new NotFoundException(type + " entry for patient", entityId);
        }
        if (rec.isEnteredInError()) {
            throw new ConflictException("ALREADY_IN_ERROR", "This entry is already marked entered in error.");
        }
        rec.setEnteredInError(true);
        rec.setErrorReason(reason.strip());
        rec.setErrorBy(users.getReferenceById(currentUser.id()));
        rec.setErrorAt(clock.instant());
        if (rec instanceof Note n) {
            n.setStatus(Note.Status.ENTERED_IN_ERROR);
        }
        audit.record("ENTERED_IN_ERROR", rec.getClass().getSimpleName(), entityId, patientId, reason);
    }
}
