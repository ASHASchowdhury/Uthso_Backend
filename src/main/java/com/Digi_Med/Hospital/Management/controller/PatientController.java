package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.PageResponse;
import com.Digi_Med.Hospital.Management.dtos.PatientDtos;
import com.Digi_Med.Hospital.Management.dtos.PatientRegistrationRequest;
import com.Digi_Med.Hospital.Management.dtos.PatientResponseDTO;
import com.Digi_Med.Hospital.Management.services.PatientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

/** Screens 2 (Patients) and 7 (Register patient), plus patient search used everywhere. */
@RestController
@RequestMapping("/api/patients")
@RequiredArgsConstructor
@Tag(name = "Patients")
public class PatientController {

    private final PatientService patientService;

    @GetMapping
    @Operation(summary = "Patients list: tab=mine|treatment|cup|followup|all, q, sort=next_visit|name|stage, page, size")
    public PageResponse<PatientDtos.PatientRow> list(@RequestParam(required = false) String tab,
                                                     @RequestParam(required = false) String q,
                                                     @RequestParam(required = false) String sort,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(required = false) Integer size) {
        return patientService.list(tab, q, sort, page, size);
    }

    @GetMapping("/search")
    @Operation(summary = "Quick search (2+ characters): name, exact MRN, mobile")
    public List<PatientDtos.SearchHit> search(@RequestParam String q) {
        return patientService.search(q);
    }

    @GetMapping("/duplicates")
    @Operation(summary = "Possible existing records by name + DOB, mobile or national ID")
    public List<PatientDtos.DuplicateMatch> duplicates(@RequestParam(required = false) String name,
                                                       @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dob,
                                                       @RequestParam(required = false) String mobile,
                                                       @RequestParam(required = false) String nid) {
        return patientService.findDuplicates(name, dob, mobile, nid);
    }

    @GetMapping("/next-mrn")
    public PatientDtos.NextMrn nextMrn() {
        return patientService.nextMrnPreview();
    }

    @PostMapping
    @Operation(summary = "Register a patient; the server assigns the MRN")
    public ResponseEntity<PatientDtos.RegisterResponse> register(@Valid @RequestBody PatientRegistrationRequest request) {
        PatientDtos.RegisterResponse created = patientService.registerPatient(request);
        return ResponseEntity.created(URI.create("/api/patients/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Identity and contact (phones masked for non-clinical roles)")
    public PatientResponseDTO identity(@PathVariable Long id) {
        return patientService.getIdentity(id);
    }

    @PutMapping("/{id}")
    public PatientResponseDTO updateDemographics(@PathVariable Long id, @Valid @RequestBody PatientRegistrationRequest request) {
        return patientService.updateDemographics(id, request);
    }

    @PatchMapping("/{id}/clinical")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateClinical(@PathVariable Long id, @Valid @RequestBody PatientDtos.UpdateClinicalRequest request) {
        patientService.updateClinical(id, request);
    }

    @PostMapping("/{id}/confirmed-primary")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Record a confirmed primary (biopsy, endoscopy, surgery or board)")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirmedPrimary(@PathVariable Long id, @Valid @RequestBody PatientDtos.ConfirmedPrimaryRequest request) {
        patientService.recordConfirmedPrimary(id, request);
    }
}
