package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.InboxDtos;
import com.Digi_Med.Hospital.Management.dtos.PatientDtos;
import com.Digi_Med.Hospital.Management.dtos.SourceRef;
import com.Digi_Med.Hospital.Management.dtos.TodayDtos;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NotificationService;
import com.Digi_Med.Hospital.Management.services.TodayService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

@Service
@RequiredArgsConstructor
public class TodayServiceImpl implements TodayService {

    private final DoctorRepository doctors;
    private final LabResultRepository labs;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final AppointmentRepository appointments;
    private final TumourBoardMeetingRepository meetings;
    private final BoardCaseRepository boardCases;
    private final NotificationRepository notificationRepo;
    private final NotificationService notifications;
    private final PatientFlags patientFlags;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public TodayDtos.Today today() {
        Long doctorId = currentUser.requireDoctorId();
        Doctor me = doctors.findById(doctorId).orElseThrow(() -> new NotFoundException("Doctor", doctorId));
        Instant now = clock.instant();
        ZoneId zone = clock.getZone();
        LocalDate today = LocalDate.now(clock);
        audit.recordView("Today", doctorId, null, null);

        List<TodayDtos.UrgentItem> urgent = new ArrayList<>();
        for (LabResult l : labs.findUnacknowledgedCriticalForDoctor(doctorId)) {
            Patient p = l.getPatient();
            urgent.add(new TodayDtos.UrgentItem("CRITICAL_LAB", "Critical result", p.getId(), p.getFullName(), p.getMrn(),
                    l.getTestName() + " " + l.getValueText() + (l.getUnit() == null ? "" : " " + l.getUnit()),
                    l.getReportedAt(), minutes(l.getReportedAt(), now), "Acknowledge",
                    "/patients/" + p.getId() + "/results", RecordMapper.source(l)));
        }
        for (CupCase c : cupCases.findForLeadDoctor(doctorId, EnumSet.of(CupCaseStatus.RUN, CupCaseStatus.EXTRACTED, CupCaseStatus.CONFIRMED))) {
            Patient p = c.getPatient();
            Optional<CupPrediction> pred = predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId());
            if (c.isStage2RerunOffered()) {
                urgent.add(new TodayDtos.UrgentItem("STAGE2_RERUN", "NGS arrived", p.getId(), p.getFullName(), p.getMrn(),
                        "Stage 1 result only. Re-run with NGS.", c.getUpdatedAt(), minutes(c.getUpdatedAt(), now),
                        "Open CUP analysis", "/ask/" + p.getId(), null));
            } else if (c.getStatus() == CupCaseStatus.RUN && pred.isPresent()) {
                CupPrediction pr = pred.get();
                urgent.add(new TodayDtos.UrgentItem("CUP_DECISION", "CUP decision waiting", p.getId(), p.getFullName(), p.getMrn(),
                        (pr.getAgreement() == CupPrediction.Agreement.DISAGREE ? "Models disagree. " : "")
                                + "AI result " + pr.getModelVersion() + " awaiting your decision.",
                        pr.getCreatedAt(), minutes(pr.getCreatedAt(), now), "Review and decide", "/ask/" + p.getId(),
                        new SourceRef("AI_RESULT", c.getId(), "CUP origin analysis " + pr.getModelVersion(), pr.getCreatedAt(),
                                pr.getRunBy().getFullName())));
            } else if (c.getStatus() == CupCaseStatus.EXTRACTED) {
                urgent.add(new TodayDtos.UrgentItem("DATA_CHECK", "Data check waiting", p.getId(), p.getFullName(), p.getMrn(),
                        "Confirm the extracted inputs before the AI can run.", c.getCreatedAt(), minutes(c.getCreatedAt(), now),
                        "Fix data", "/fix/" + p.getId(), null));
            }
        }
        // critical first, then oldest first within a kind
        List<String> order = List.of("CRITICAL_LAB", "CUP_DECISION", "STAGE2_RERUN", "DATA_CHECK");
        urgent.sort(Comparator.comparing((TodayDtos.UrgentItem u) -> order.indexOf(u.kind()))
                .thenComparing(TodayDtos.UrgentItem::since));

        List<Appointment> todays = appointments.findForDoctorBetween(doctorId, today.atStartOfDay(zone).toInstant(),
                today.plusDays(1).atStartOfDay(zone).toInstant()).stream()
                .filter(a -> a.getStatus() != Appointment.Status.CANCELLED).toList();
        Map<Long, List<PatientDtos.Flag>> flags = patientFlags.flagsFor(todays.stream().map(a -> a.getPatient().getId()).toList());
        List<TodayDtos.ClinicSlot> clinic = todays.stream().map(a -> new TodayDtos.ClinicSlot(a.getId(), a.getStartAt(),
                a.getVisitType().label(), a.getStatus().label(), a.getPatient().getId(), a.getPatient().getFullName(),
                a.getPatient().getMrn(), a.getPatient().getDiagnosis(),
                flags.getOrDefault(a.getPatient().getId(), List.of()).stream().map(PatientDtos.Flag::label).toList())).toList();

        List<TodayDtos.ResultToReview> toReview = labs.findUnreviewedForDoctor(doctorId).stream().map(l ->
                new TodayDtos.ResultToReview("lab", l.getId(), l.getPatient().getId(), l.getPatient().getFullName(),
                        l.getTestName() + " " + l.getValueText() + (l.getUnit() == null ? "" : " " + l.getUnit()),
                        l.getReportedAt(), RecordMapper.flagLetter(l))).toList();

        List<InboxDtos.TaskView> tasks = notifications.myOpenTasks();

        TodayDtos.NextBoard board = meetings.findFirstByEndsAtAfterAndStatusNotOrderByStartsAtAsc(now, TumourBoardMeeting.Status.CLOSED)
                .map(m -> {
                    List<BoardCase> cases = boardCases.findForMeeting(m.getId());
                    long mine = cases.stream().filter(bc -> bc.getPatient().getLeadDoctor().getId().equals(doctorId)).count();
                    return new TodayDtos.NextBoard(m.getId(), m.getStartsAt(), m.getRoom(), cases.size(), mine);
                }).orElse(null);

        long unread = notificationRepo.countByRecipientIdAndReadAtIsNull(currentUser.id());
        return new TodayDtos.Today(today, me.getShortName(),
                new TodayDtos.Counts(urgent.size(), clinic.size(), toReview.size(), tasks.size(), unread),
                urgent, clinic, toReview, tasks, board);
    }

    private static long minutes(Instant since, Instant now) {
        return since == null ? 0 : Math.max(0, Duration.between(since, now).toMinutes());
    }
}
