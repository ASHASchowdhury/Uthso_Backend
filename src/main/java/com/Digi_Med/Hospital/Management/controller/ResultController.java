package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.services.ResultService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** Acknowledging critical values, signing results, and result entry from the lab / report systems. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Results")
public class ResultController {

    private static final String INGEST = "hasAnyRole('DOCTOR','ADMIN')";

    private final ResultService resultService;

    @PostMapping("/api/results/{id}/acknowledge")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Acknowledge a critical lab (records who and when; undo within 10 s)")
    public RecordDtos.LabView acknowledge(@PathVariable Long id) {
        return resultService.acknowledge(id);
    }

    @PostMapping("/api/results/{id}/acknowledge/undo")
    @PreAuthorize("hasRole('DOCTOR')")
    public RecordDtos.LabView undo(@PathVariable Long id) {
        return resultService.undoAcknowledge(id);
    }

    @PostMapping("/api/results/{kind}/{id}/sign")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Sign (review) a result: kind = lab | pathology | imaging | ngs")
    public void sign(@PathVariable String kind, @PathVariable Long id) {
        resultService.sign(kind, id);
    }

    @PostMapping("/api/patients/{patientId}/labs")
    @PreAuthorize(INGEST)
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.CreatedRef addLab(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.LabResultRequest request) {
        return resultService.addLab(patientId, request);
    }

    @PostMapping("/api/patients/{patientId}/imaging")
    @PreAuthorize(INGEST)
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.CreatedRef addImaging(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.ImagingRequest request) {
        return resultService.addImaging(patientId, request);
    }

    @PostMapping("/api/patients/{patientId}/pathology")
    @PreAuthorize(INGEST)
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.CreatedRef addPathology(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.PathologyRequest request) {
        return resultService.addPathology(patientId, request);
    }

    @PostMapping("/api/patients/{patientId}/ngs")
    @PreAuthorize(INGEST)
    @ResponseStatus(HttpStatus.CREATED)
    public RecordDtos.CreatedRef addNgs(@PathVariable Long patientId, @Valid @RequestBody RecordDtos.NgsRequest request) {
        return resultService.addNgs(patientId, request);
    }
}
