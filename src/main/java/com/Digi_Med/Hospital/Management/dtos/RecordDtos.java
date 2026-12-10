package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.ClinicalOrder;
import com.Digi_Med.Hospital.Management.models.IhcStatus;
import com.Digi_Med.Hospital.Management.models.ImagingReport;
import com.Digi_Med.Hospital.Management.models.MsiStatus;
import com.Digi_Med.Hospital.Management.models.Note;
import com.Digi_Med.Hospital.Management.models.PatientDocument;
import jakarta.validation.constraints.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Patient record (screen 3), its tabs, and the writes made from it. */
public final class RecordDtos {

    private RecordDtos() {
    }

    // ---------------------------------------------------------------- summary
    public record Summary(Header header, Safety safety, boolean clinicalAccess, Diagnosis diagnosis,
                          List<PathwayStep> pathway, CupReadiness cupReadiness, List<KeyResult> keyResults,
                          List<ProblemView> problems, List<NoteView> notes) { }

    public record Header(Long id, String initials, String name, String nameBn, int age, String sex, LocalDate dateOfBirth,
                         String mrn, boolean cup) { }

    /** Allergies are never blank: "Not recorded" with allergiesRecorded=false when unknown. */
    public record Safety(String allergies, boolean allergiesRecorded, Integer ecog, String bloodGroup,
                         Long leadDoctorId, String leadDoctor, String phone) { }

    public record Tag(String label, String tone) { }

    public record Diagnosis(String text, String detail, String stage, Tag status) { }

    /** state: DONE, NOW, NEXT. source opens the document behind the step. */
    public record PathwayStep(String key, String label, Instant date, String state, SourceRef source) { }

    /** Ready for CUP AI box. NGS is optional: without it the AI runs Stage 1 only. */
    public record CupReadiness(ReadinessItem pathology, ReadinessItem ihc, ReadinessItem petct, ReadinessItem ngs,
                               boolean canRun, int stage, String note, String missingFocus) { }

    public record ReadinessItem(String label, boolean present, String detail, SourceRef source) { }

    /** flag: H, L or null; critical adds the word "Critical". */
    public record KeyResult(Long id, String test, String value, String unit, String flag, boolean critical,
                            String range, Instant date, SourceRef source) { }

    public record ProblemView(Long id, String name, boolean active, List<MedicationView> medications) { }

    public record MedicationView(Long id, String name, String dose, String frequency, String route, boolean active) { }

    public record NoteView(Long id, Instant date, String author, String specialty, String title, String text,
                           String type, String status, String origin, boolean enteredInError, String errorReason) { }

    // ---------------------------------------------------------------- tabs
    public record LabView(Long id, String test, String panel, String value, String unit, String flag, boolean critical,
                          String range, Instant reportedAt, String source, boolean reviewed, String reviewedBy,
                          Instant acknowledgedAt, String acknowledgedBy, boolean enteredInError, String errorReason) { }

    /** kind: PATHOLOGY, IMAGING, NGS. */
    public record ReportSummary(String kind, Long id, String title, Instant reportedAt, String source, boolean reviewed,
                                String reviewedBy, boolean enteredInError) { }

    public record ResultsTab(List<LabView> labs, List<ReportSummary> reports, int unreviewed) { }

    public record TrendPoint(Long id, Instant date, String value, Double numeric, String flag, boolean critical) { }

    public record LabTrend(String test, String unit, String range, List<TrendPoint> points) { }

    public record ImagingView(Long id, String modality, String title, String reportText, String impression,
                              String author, Instant reportedAt, String source, boolean outsideReport, boolean reviewed,
                              String reviewedBy, boolean enteredInError, String errorReason) { }

    public record IhcView(String marker, IhcStatus result) { }

    public record PathologyView(Long id, String title, String specimen, String diagnosisText, String reportText,
                                String pathologist, Instant reportedAt, String source, List<IhcView> ihc,
                                boolean reviewed, String reviewedBy, boolean enteredInError, String errorReason) { }

    public record NgsView(Long id, String lab, List<String> genes, List<String> cnvs, List<String> fusions, Double tmb,
                          String msi, List<String> signatures, Instant reportedAt, String source, Long documentId,
                          boolean reviewed, String reviewedBy, boolean enteredInError) { }

    public record OrderView(Long id, String test, String urgency, String reason, String status, String orderedBy,
                            Instant orderedAt) { }

    public record VitalsView(Long id, Instant recordedAt, String recordedBy, Integer systolic, Integer diastolic,
                             Integer pulse, Integer respiratoryRate, Double temperatureC, Integer spo2, Double weightKg) { }

    public record TreatmentTab(List<ProblemView> problems, List<MedicationView> unlinkedMedications,
                               List<OrderView> orders, List<NoteView> boardAndDecisionNotes) { }

    public record DocumentView(Long id, String type, String title, String fileName, String contentType, long sizeBytes,
                               String source, LocalDate documentDate, boolean uploadedAtRegistration, String uploadedBy,
                               Instant uploadedAt, boolean enteredInError) { }

    // ---------------------------------------------------------------- writes
    public record NoteRequest(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 20000) String text,
                              Note.Type type, boolean sign) { }

    public record DraftUpdate(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 20000) String text) { }

    /** Ask Utsho "Add to note as draft". origin must be "ask-utsho". */
    public record AssistantDraftRequest(@NotBlank @Size(max = 20000) String text, @NotBlank String origin) { }

    public record OrderRequest(@NotBlank @Size(max = 200) String test, @NotNull ClinicalOrder.Urgency urgency,
                               @Size(max = 1000) String reason) { }

    public record VitalsRequest(@Min(40) @Max(300) Integer systolic, @Min(20) @Max(200) Integer diastolic,
                                @Min(20) @Max(250) Integer pulse, @Min(4) @Max(80) Integer respiratoryRate,
                                @DecimalMin("30.0") @DecimalMax("45.0") Double temperatureC,
                                @Min(50) @Max(100) Integer spo2, @DecimalMin("1.0") @DecimalMax("400.0") Double weightKg) { }

    public record ProblemRequest(@NotBlank @Size(max = 200) String name, LocalDate onsetDate) { }

    public record MedicationRequest(@NotBlank @Size(max = 200) String name, @Size(max = 100) String dose,
                                    @Size(max = 100) String frequency, @Size(max = 50) String route, Long problemId,
                                    LocalDate startDate) { }

    public record EnteredInErrorRequest(@NotBlank(message = "A reason is required") @Size(max = 500) String reason) { }

    // ---------------------------------------------------------------- result ingestion (lab system / report entry)
    public record LabResultRequest(@NotBlank @Size(max = 120) String testName, @Size(max = 120) String panel,
                                   @NotBlank @Size(max = 60) String valueText, Double valueNumeric,
                                   @Size(max = 30) String unit, Double rangeLow, Double rangeHigh,
                                   @Size(max = 60) String rangeText, boolean critical, Instant reportedAt,
                                   @Size(max = 200) String source) { }

    public record ImagingRequest(@NotNull ImagingReport.Modality modality, @NotBlank @Size(max = 200) String title,
                                 @Size(max = 20000) String reportText, @Size(max = 5000) String impression,
                                 @Size(max = 160) String authorName, boolean outsideReport, Instant reportedAt,
                                 @Size(max = 200) String source) { }

    public record PathologyRequest(@NotBlank @Size(max = 200) String title, @Size(max = 200) String specimen,
                                   @Size(max = 5000) String diagnosisText, @Size(max = 20000) String reportText,
                                   @Size(max = 160) String pathologistName, Map<String, IhcStatus> ihc,
                                   Instant reportedAt, @Size(max = 200) String source) { }

    public record NgsRequest(@Size(max = 200) String labName, List<String> genes, List<String> cnvs,
                             List<String> fusions, @DecimalMin("0.0") @DecimalMax("500.0") Double tmb, MsiStatus msi,
                             List<String> signatures, Instant reportedAt, @Size(max = 200) String source,
                             Long documentId) { }

    public record CreatedRef(Long id) { }

    public record DocumentUploadMeta(PatientDocument.Type type, String title, String source, LocalDate documentDate,
                                     boolean uploadedAtRegistration) { }
}
