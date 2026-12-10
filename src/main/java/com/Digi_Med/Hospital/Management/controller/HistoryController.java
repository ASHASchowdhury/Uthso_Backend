package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.HistoryDtos;
import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.models.BackgroundEntry;
import com.Digi_Med.Hospital.Management.services.HistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/** Screen 8: history timeline and background. */
@RestController
@RequestMapping("/api/patients/{patientId}")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
@Tag(name = "History")
public class HistoryController {

    private final HistoryService historyService;

    @GetMapping("/history")
    @Operation(summary = "Timeline grouped by month. type = VISIT|LAB|IMAGING|PATHOLOGY|GENOMICS|AI_RESULT|DOCUMENT")
    public HistoryDtos.Timeline history(@PathVariable Long patientId,
                                        @RequestParam(required = false) String type,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return historyService.timeline(patientId, type, from, to);
    }

    @PostMapping("/history/{type}/{entityId}/entered-in-error")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Mark an entry entered in error (it stays visible, struck through)")
    public void enteredInError(@PathVariable Long patientId, @PathVariable String type, @PathVariable Long entityId,
                               @Valid @RequestBody RecordDtos.EnteredInErrorRequest request) {
        historyService.markEnteredInError(patientId, type, entityId, request.reason());
    }

    @GetMapping("/background")
    public List<HistoryDtos.BackgroundSection> background(@PathVariable Long patientId) {
        return historyService.background(patientId);
    }

    @PutMapping("/background/{section}")
    public HistoryDtos.BackgroundSection updateBackground(@PathVariable Long patientId, @PathVariable BackgroundEntry.Section section,
                                                         @Valid @RequestBody HistoryDtos.BackgroundUpdate request) {
        return historyService.updateBackground(patientId, section, request.text());
    }
}
