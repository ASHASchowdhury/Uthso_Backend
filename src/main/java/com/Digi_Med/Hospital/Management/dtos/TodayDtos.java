package com.Digi_Med.Hospital.Management.dtos;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Screen 1: the doctor's day. Urgent things come first. */
public final class TodayDtos {

    private TodayDtos() {
    }

    /** kind: CRITICAL_LAB, CUP_DECISION, STAGE2_RERUN, DATA_CHECK. Every item names its source. */
    public record UrgentItem(String kind, String label, Long patientId, String patientName, String mrn, String detail,
                             Instant since, long minutesWaiting, String action, String link, SourceRef source) { }

    public record ClinicSlot(Long appointmentId, Instant start, String visitType, String status, Long patientId,
                             String patientName, String mrn, String diagnosis, List<String> flags) { }

    public record ResultToReview(String kind, Long id, Long patientId, String patientName, String title,
                                 Instant reportedAt, String flag) { }

    public record NextBoard(Long meetingId, Instant startsAt, String room, long cases, long myCases) { }

    public record Counts(int urgent, int clinic, int resultsToReview, int tasks, long unreadNotifications) { }

    public record Today(LocalDate date, String greetingName, Counts counts, List<UrgentItem> urgent,
                        List<ClinicSlot> clinic, List<ResultToReview> resultsToReview, List<InboxDtos.TaskView> tasks,
                        NextBoard nextBoard) { }
}
