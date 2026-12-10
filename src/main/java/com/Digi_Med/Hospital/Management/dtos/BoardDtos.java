package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.BoardCase;
import com.Digi_Med.Hospital.Management.models.CancerSite;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Screen 7: tumour board. */
public final class BoardDtos {

    private BoardDtos() {
    }

    public record AttendeeView(Long userId, String name, String specialty, boolean chair) { }

    public record ActionView(Long id, String task, Long ownerId, String ownerName, LocalDate dueDate, Long taskId) { }

    public record CaseView(Long id, int order, Instant slotAt, Long patientId, String patientName, String mrn, int age,
                           String sex, String question, String agendaTag, String presentedBy, String keyFindings,
                           String aiSummary, String aiModelVersion, String notes, String consensusSite,
                           String consensusSiteLabel, String consensusOther, String plan, String planLabel, String status,
                           List<ActionView> actions, Long carriedFromId, Long version) { }

    public record MeetingView(Long id, Instant startsAt, Instant endsAt, String room, String videoLink, Long chairId,
                              String chairName, String status, boolean iAmChair, List<AttendeeView> attendees,
                              List<CaseView> cases) { }

    public record MeetingSummary(Long id, Instant startsAt, String room, String status, String chairName, long cases) { }

    public record AttendeeRequest(@NotNull Long userId, @Size(max = 100) String specialty) { }

    public record MeetingRequest(@NotNull Instant startsAt, @NotNull Instant endsAt, @Size(max = 100) String room,
                                 @Size(max = 500) String videoLink, @NotNull Long chairUserId,
                                 @Valid List<AttendeeRequest> attendees) { }

    public record AddCaseRequest(@NotNull Long patientId, @NotBlank @Size(max = 500) String question,
                                 @Size(max = 40) String agendaTag, Long presentedByUserId, Instant slotAt,
                                 @Size(max = 4000) String keyFindings) { }

    public record NotesRequest(@NotNull @Size(max = 10000) String notes, @NotNull Long version) { }

    public record ActionRequest(@NotBlank @Size(max = 300) String task, @NotNull Long ownerUserId, LocalDate dueDate) { }

    /** Chair only. consensusSite null + consensusOther for a site outside the model's list. */
    public record OutcomeRequest(CancerSite consensusSite, @Size(max = 200) String consensusOther,
                                 @NotNull BoardCase.Plan plan, @Valid List<ActionRequest> actions,
                                 @Size(max = 2000) String summary, @NotNull Long version) { }

    public record OutcomeResult(CaseView boardCase, Long noteId, Long decisionId, List<Long> taskIds, Long carriedToCaseId) { }
}
