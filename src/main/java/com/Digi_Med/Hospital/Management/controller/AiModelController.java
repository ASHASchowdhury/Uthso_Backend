package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.AiModelDtos;
import com.Digi_Med.Hospital.Management.dtos.PageResponse;
import com.Digi_Med.Hospital.Management.models.AiModelVersion;
import com.Digi_Med.Hospital.Management.services.AiModelService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

/** Screen 11: AI model card, usage, audit log and exports. */
@RestController
@RequestMapping("/api/ai")
@RequiredArgsConstructor
@Tag(name = "AI model")
public class AiModelController {

    private final AiModelService aiModelService;

    @GetMapping("/models")
    public List<AiModelDtos.ModelSummary> models() {
        return aiModelService.models();
    }

    @GetMapping("/models/card")
    @Operation(summary = "Model card of the active model")
    public AiModelDtos.Card activeCard() {
        return aiModelService.card(null);
    }

    @GetMapping("/models/{version}/card")
    public AiModelDtos.Card card(@PathVariable String version) {
        return aiModelService.card(version);
    }

    @PostMapping(value = "/models", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a model release with its evaluation results.json")
    public AiModelDtos.ModelSummary release(@RequestParam String version,
                                            @RequestParam(required = false) AiModelVersion.Status status,
                                            @RequestParam(required = false) String statusLine,
                                            @RequestParam(required = false) String purpose,
                                            @RequestParam(defaultValue = "false") boolean activate,
                                            @RequestPart(value = "results", required = false) MultipartFile results) throws IOException {
        return aiModelService.release(version, status, statusLine, purpose, results == null ? null : results.getBytes(), activate);
    }

    @PostMapping("/models/{version}/activate")
    @PreAuthorize("hasRole('ADMIN')")
    public AiModelDtos.ModelSummary activate(@PathVariable String version) {
        return aiModelService.activate(version);
    }

    @GetMapping("/usage")
    @PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")
    @Operation(summary = "AI runs and doctors' decisions. mine=true: only my own.")
    public AiModelDtos.Usage usage(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(defaultValue = "false") boolean mine) {
        return aiModelService.usage(from, to, mine);
    }

    @GetMapping("/audit")
    @PreAuthorize("hasRole('ADMIN')")
    public PageResponse<AiModelDtos.AuditView> audit(@RequestParam(required = false) Long patientId,
                                                     @RequestParam(required = false) Long userId,
                                                     @RequestParam(required = false) String action,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                     @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                     @RequestParam(defaultValue = "0") int page,
                                                     @RequestParam(defaultValue = "25") int size) {
        return aiModelService.audit(patientId, userId, action, from, to, page, size);
    }

    @GetMapping(value = "/audit/export.csv", produces = "text/csv")
    @PreAuthorize("hasRole('ADMIN')")
    public void exportAudit(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                            HttpServletResponse response) throws IOException {
        response.setContentType("text/csv; charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"utsho-audit.csv\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Writer w = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        aiModelService.exportAuditCsv(from, to, w);
    }

    @GetMapping(value = "/research-export", produces = "application/x-ndjson")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "De-identified CUP cases, only for patients who gave research consent (JSON lines)")
    public void researchExport(HttpServletResponse response) throws IOException {
        response.setContentType("application/x-ndjson; charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"utsho-research.jsonl\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Writer w = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        aiModelService.exportResearch(w);
    }
}
