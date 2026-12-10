package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.services.NoteService;
import com.Digi_Med.Hospital.Management.services.PatientRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
@Tag(name = "Notes")
public class NoteController {

    private final NoteService noteService;
    private final PatientRecordService recordService;

    @PutMapping("/api/notes/{noteId}")
    @Operation(summary = "Autosave a draft (author only)")
    public RecordDtos.NoteView autosave(@PathVariable Long noteId, @Valid @RequestBody RecordDtos.DraftUpdate request) {
        return noteService.updateDraft(noteId, request);
    }

    @PostMapping("/api/notes/{noteId}/sign")
    @Operation(summary = "Sign a draft; signed notes cannot be changed")
    public RecordDtos.NoteView sign(@PathVariable Long noteId) {
        return noteService.sign(noteId);
    }

    @PostMapping("/api/medications/{medicationId}/stop")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stopMedication(@PathVariable Long medicationId) {
        recordService.stopMedication(medicationId);
    }
}
