package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.BoardDtos;
import com.Digi_Med.Hospital.Management.services.TumourBoardService;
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

/** Screen 7: tumour board. Clinical staff view and discuss; the chair records outcomes; admin coordinates. */
@RestController
@RequestMapping("/api/board")
@RequiredArgsConstructor
@Tag(name = "Tumour board")
public class TumourBoardController {

    private final TumourBoardService boardService;

    @GetMapping("/meetings")
    public List<BoardDtos.MeetingSummary> meetings(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                   @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return boardService.meetings(from, to);
    }

    @GetMapping("/next")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public BoardDtos.MeetingView next() {
        return boardService.next();
    }

    @GetMapping("/meetings/{id}")
    @PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
    public BoardDtos.MeetingView meeting(@PathVariable Long id) {
        return boardService.meeting(id);
    }

    @PostMapping("/meetings")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public BoardDtos.MeetingView create(@Valid @RequestBody BoardDtos.MeetingRequest request) {
        return boardService.createMeeting(request);
    }

    @PostMapping("/meetings/{id}/cases")
    @PreAuthorize("hasAnyRole('DOCTOR','ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    public BoardDtos.CaseView addCase(@PathVariable Long id, @Valid @RequestBody BoardDtos.AddCaseRequest request) {
        return boardService.addCase(id, request);
    }

    @PutMapping("/cases/{caseId}/notes")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Discussion notes (send the version you saw)")
    public BoardDtos.CaseView notes(@PathVariable Long caseId, @Valid @RequestBody BoardDtos.NotesRequest request) {
        return boardService.updateNotes(caseId, request);
    }

    @PostMapping("/meetings/{id}/start")
    @PreAuthorize("hasRole('DOCTOR')")
    public BoardDtos.MeetingView start(@PathVariable Long id) {
        return boardService.start(id);
    }

    @PostMapping("/cases/{caseId}/outcome")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "Chair only: consensus, plan, actions. Creates tasks, a signed note and a board decision.")
    public BoardDtos.OutcomeResult outcome(@PathVariable Long caseId, @Valid @RequestBody BoardDtos.OutcomeRequest request) {
        return boardService.recordOutcome(caseId, request);
    }

    @PostMapping("/meetings/{id}/close")
    @PreAuthorize("hasRole('DOCTOR')")
    public BoardDtos.MeetingView close(@PathVariable Long id) {
        return boardService.close(id);
    }
}
