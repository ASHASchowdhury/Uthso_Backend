package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.models.PatientDocument;
import com.Digi_Med.Hospital.Management.services.DocumentService;
import com.Digi_Med.Hospital.Management.services.NoteService;
import com.Digi_Med.Hospital.Management.services.PatientRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.List;

/** Screen 3: patient record summary, tabs and the entries made from it. */
@RestController
@RequestMapping("/api/patients/{patientId}")
@RequiredArgsConstructor
@Tag(name = "Patient record")
public class PatientRecordController {

    private static final String CLINICAL = "hasAnyRole('DOCTOR','NURSE')";

    private final PatientRecordService recordService;
    private final NoteService noteService;
    private final DocumentService documentService;

    @GetMapping("/summary")
    @Operation(summary = "Header, safety strip, diagnosis, pathway, CUP readiness, key results, problems, notes. Front desk gets identity and contact only.")
    public RecordDtos.Summary summary(@PathVariable Long patientId) {
        return recordService.summary(patientId);
    }

    @GetMapping("/results")
    @PreAuthorize(CLINICAL)
    public RecordDtos.ResultsTab results(@PathVariable Long patientId) {
        return recordService.results(patientId);
    }

    @GetMapping("/results/trend")
    @PreAuthorize(CLINICAL)
    @Operation(summary = "One test over time")
    public RecordDtos.LabTrend trend(@PathVariable Long patientId, @RequestParam String test) {
        return recordService.labTrend(patientId, test);
    }

    @GetMapping("/imaging")
    @PreAuthorize(CLINICAL)
    public List<RecordDtos.ImagingView> imaging(@PathVariable Long patientId) {
        return recordService.imaging(patientId);
    }

    @GetMapping("/pathology")
    @PreAuthorize(CLINICAL)
    public List<RecordDtos.PathologyView> pathology(@PathVariable Long patientId) {
        return recordService.pathology(patientId);
    }

    @GetMapping("/ngs")
    @PreAuthorize(CLINICAL)
    public List<RecordDtos.NgsView> ngs(@PathVariable Long patientId) {
        return recordService.ngs(patientId);
    }

    @GetMapping("/treatment")
    @PreAuthorize(CLINICAL)
    public RecordDtos.TreatmentTab treatment(@PathVariable Long patientId) {
        return recordService.treatment(patientId);
    }

    @GetMapping("/notes")
    @PreAuthorize(CLINICAL)
    public List<RecordDtos.NoteView> notes(@PathVariable Long patientId) {
        return recordService.notes(patientId);
    }

    @PostMapping("/notes")
    @PreAuthorize(CLINICAL)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Write a note (sign=false keeps it as a draft for autosave)")
    public RecordDtos.NoteView writeNote(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.NoteRequest request) {
        return noteService.create(patientId, request);
    }

    @PostMapping("/notes/draft")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Ask Utsho: add to note as an unsigned draft")
    public RecordDtos.NoteView assistantDraft(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.AssistantDraftRequest request) {
        return noteService.createAssistantDraft(patientId, request);
    }

    @GetMapping("/vitals")
    @PreAuthorize(CLINICAL)
    public List<RecordDtos.VitalsView> vitals(@PathVariable Long patientId) {
        return recordService.vitals(patientId);
    }

    @PostMapping("/vitals")
    @PreAuthorize(CLINICAL)
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.VitalsView recordVitals(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.VitalsRequest request) {
        return recordService.recordVitals(patientId, request);
    }

    @PostMapping("/orders")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Order a test (only a doctor can submit; Ask Utsho can only prefill the form)")
    public RecordDtos.OrderView order(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.OrderRequest request) {
        return recordService.placeOrder(patientId, request);
    }

    @PostMapping("/problems")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.ProblemView addProblem(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.ProblemRequest request) {
        return recordService.addProblem(patientId, request);
    }

    @PostMapping("/medications")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.MedicationView addMedication(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.MedicationRequest request) {
        return recordService.addMedication(patientId, request);
    }

    @GetMapping("/documents")
    public List<RecordDtos.DocumentView> documents(@PathVariable Long patientId) {
        return documentService.list(patientId);
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload a referral letter, report or outside record (PDF, JPEG or PNG)")
    public RecordDtos.DocumentView upload(@PathVariable Long patientId,
                                          @RequestPart("file") MultipartFile file,
                                          @RequestParam(defaultValue = "REFERRAL") PatientDocument.Type type,
                                          @RequestParam(required = false) String title,
                                          @RequestParam(required = false) String source,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate documentDate,
                                          @RequestParam(defaultValue = "false") boolean atRegistration) {
        return documentService.upload(patientId, file,
                new RecordDtos.DocumentUploadMeta(type, title, source, documentDate, atRegistration));
    }
}
