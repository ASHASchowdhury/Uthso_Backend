package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.CupDtos;
import com.Digi_Med.Hospital.Management.services.CupService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Screens 5 (Ask Utsho CUP) and 6 (Fix data). Doctors only: AI suggests, the doctor signs. */
@RestController
@RequestMapping("/api/patients/{patientId}/cup")
@RequiredArgsConstructor
@PreAuthorize("hasRole('DOCTOR')")
@Tag(name = "CUP origin analysis")
public class CupController {

    private final CupService cupService;

    @GetMapping
    @Operation(summary = "Case, readiness, latest AI result, signed decisions")
    public CupDtos.CaseView caseView(@PathVariable Long patientId) {
        return cupService.caseView(patientId);
    }

    @PostMapping("/extract")
    @Operation(summary = "Pull inputs from the record into a new input version")
    public CupDtos.CaseInputs extract(@PathVariable Long patientId) {
        return cupService.extract(patientId);
    }

    @GetMapping("/inputs")
    public CupDtos.CaseInputs inputs(@PathVariable Long patientId) {
        return cupService.inputs(patientId);
    }

    @PutMapping("/inputs")
    @Operation(summary = "Correct inputs (reason required); creates a new version and resets confirmation")
    public CupDtos.CaseInputs updateInputs(@PathVariable Long patientId, @Valid @RequestBody CupDtos.UpdateInputsRequest request) {
        return cupService.updateInputs(patientId, request);
    }

    @PostMapping("/confirm")
    @Operation(summary = "Doctor confirms the inputs; required before any run")
    public CupDtos.CaseInputs confirm(@PathVariable Long patientId, @Valid @RequestBody CupDtos.VersionRequest request) {
        return cupService.confirm(patientId, request);
    }

    @PostMapping("/run")
    @Operation(summary = "Run the models on the confirmed inputs. 503 AI_UNAVAILABLE: AI is unavailable, try again.")
    public CupDtos.PredictionView run(@PathVariable Long patientId, @Valid @RequestBody CupDtos.RunRequest request) {
        return cupService.run(patientId, request);
    }

    @PostMapping("/decision")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Sign a decision: AGREE, DIFFERENT (site + reason) or BOARD. Replacing one needs a reason.")
    public CupDtos.DecisionView decide(@PathVariable Long patientId, @Valid @RequestBody CupDtos.DecisionRequest request) {
        return cupService.decide(patientId, request);
    }

    @GetMapping("/explain")
    public CupDtos.Explanation explain(@PathVariable Long patientId, @RequestParam(required = false) Long predictionId) {
        return cupService.explain(patientId, predictionId);
    }

    @GetMapping("/board-summary")
    public CupDtos.BoardSummary boardSummary(@PathVariable Long patientId) {
        return cupService.boardSummary(patientId);
    }

    @PostMapping(value = "/ngs-upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Upload an NGS report PDF; it is read on this server and added as an unsigned result")
    public CupDtos.NgsUploadResult ngsUpload(@PathVariable Long patientId, @RequestPart("file") MultipartFile file) {
        return cupService.uploadNgs(patientId, file);
    }
}
