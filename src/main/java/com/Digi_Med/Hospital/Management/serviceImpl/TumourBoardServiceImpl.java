package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.BoardDtos;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.ForbiddenOperationException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class TumourBoardServiceImpl implements TumourBoardService {

    private final TumourBoardMeetingRepository meetings;
    private final DoctorRepository doctors;
    private final BoardCaseRepository boardCases;
    private final PatientRepository patients;
    private final UserRepository users;
    private final CupCaseRepository cupCases;
    private final CupPredictionRepository predictions;
    private final ReviewDecisionRepository decisions;
    private final CupService cupService;
    private final NoteService noteService;
    private final NotificationService notifications;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    // ------------------------------------------------------------------ reads

    @Override
    @Transactional(readOnly = true)
    public List<BoardDtos.MeetingSummary> meetings(LocalDate from, LocalDate to) {
        ZoneId zone = clock.getZone();
        LocalDate f = from == null ? LocalDate.now(clock).minusDays(30) : from;
        LocalDate t = to == null ? LocalDate.now(clock).plusDays(60) : to;
        return meetings.findByStartsAtBetweenOrderByStartsAt(f.atStartOfDay(zone).toInstant(), t.plusDays(1).atStartOfDay(zone).toInstant())
                .stream().map(m -> new BoardDtos.MeetingSummary(m.getId(), m.getStartsAt(), m.getRoom(), m.getStatus().name(),
                        m.getChair().getFullName(), boardCases.countByMeetingId(m.getId()))).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public BoardDtos.MeetingView next() {
        TumourBoardMeeting m = meetings.findFirstByEndsAtAfterAndStatusNotOrderByStartsAtAsc(clock.instant(), TumourBoardMeeting.Status.CLOSED)
                .orElseThrow(() -> new NotFoundException("Upcoming tumour board", "next"));
        return view(m, true);
    }

    @Override
    @Transactional(readOnly = true)
    public BoardDtos.MeetingView meeting(Long meetingId) {
        return view(load(meetingId), true);
    }

    // ------------------------------------------------------------------ setup

    @Override
    @Transactional
    public BoardDtos.MeetingView createMeeting(BoardDtos.MeetingRequest r) {
        if (!r.endsAt().isAfter(r.startsAt())) {
            throw new BusinessRuleException("VALIDATION_FAILED", "The meeting must end after it starts", "endsAt");
        }
        User chair = doctorUser(r.chairUserId(), "chairUserId");
        TumourBoardMeeting m = new TumourBoardMeeting();
        m.setStartsAt(r.startsAt());
        m.setEndsAt(r.endsAt());
        m.setRoom(r.room());
        m.setVideoLink(r.videoLink());
        m.setChair(chair);
        addAttendee(m, chair, specialtyOf(chair, null), true);
        if (r.attendees() != null) {
            for (BoardDtos.AttendeeRequest a : r.attendees()) {
                if (!a.userId().equals(chair.getId())) {
                    User u = users.findById(a.userId()).filter(x -> x.getRole().isClinical())
                            .orElseThrow(() -> new BusinessRuleException("VALIDATION_FAILED", "Attendees must be clinical staff", "attendees"));
                    addAttendee(m, u, specialtyOf(u, a.specialty()), false);
                }
            }
        }
        meetings.save(m);
        audit.record("CREATE", "TumourBoardMeeting", m.getId(), null, "chair " + chair.getId() + ", " + m.getAttendees().size() + " attendees");
        return view(m, false);
    }

    private String specialtyOf(User u, String given) {
        if (given != null && !given.isBlank()) {
            return given.strip();
        }
        return doctors.findByUserId(u.getId()).map(Doctor::getSpecialization)
                .orElse(u.getRole() == Role.NURSE ? "Oncology nursing" : "Clinical");
    }

    private static void addAttendee(TumourBoardMeeting m, User u, String specialty, boolean chair) {
        BoardAttendee a = new BoardAttendee();
        a.setMeeting(m);
        a.setUser(u);
        a.setSpecialty(specialty);
        a.setChair(chair);
        m.getAttendees().add(a);
    }

    @Override
    @Transactional
    public BoardDtos.CaseView addCase(Long meetingId, BoardDtos.AddCaseRequest r) {
        TumourBoardMeeting m = load(meetingId);
        if (m.getStatus() == TumourBoardMeeting.Status.CLOSED) {
            throw new BusinessRuleException("MEETING_CLOSED", "This meeting is closed.");
        }
        Patient p = patients.findById(r.patientId()).orElseThrow(() -> new NotFoundException("Patient", r.patientId()));
        if (boardCases.findForMeeting(meetingId).stream().anyMatch(bc -> bc.getPatient().getId().equals(p.getId()))) {
            throw new ConflictException("ALREADY_LISTED", "This patient is already on this board's list.");
        }
        BoardCase bc = newCase(m, p, r.question(), r.agendaTag(), r.keyFindings(), r.slotAt(), null);
        bc.setPresentedBy(r.presentedByUserId() == null ? p.getLeadDoctor().getUser() : doctorUser(r.presentedByUserId(), "presentedByUserId"));
        boardCases.save(bc);
        audit.record("ADD_BOARD_CASE", "BoardCase", bc.getId(), p.getId(), "meeting " + meetingId);
        return caseView(bc);
    }

    private BoardCase newCase(TumourBoardMeeting m, Patient p, String question, String tag, String findings, Instant slot, Long carriedFrom) {
        BoardCase bc = new BoardCase();
        bc.setMeeting(m);
        bc.setPatient(p);
        bc.setQuestion(question);
        bc.setAgendaTag(tag != null ? tag : p.isCup() ? "CUP" : null);
        bc.setKeyFindings(findings);
        bc.setSlotAt(slot);
        bc.setOrderIndex((int) boardCases.countByMeetingId(m.getId()) + 1);
        bc.setCarriedFromId(carriedFrom);
        bc.setPresentedBy(p.getLeadDoctor().getUser());
        Optional<CupCase> cup = cupCases.findFirstByPatientIdOrderByCreatedAtDesc(p.getId());
        cup.ifPresent(c -> {
            bc.setCupCase(c);
            if (predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId()).isPresent()) {
                // the record-based board summary; the AI part is labelled with its model version
                bc.setAiSummary(cupService.boardSummary(p.getId()).text());
            }
        });
        return bc;
    }

    @Override
    @Transactional
    public BoardDtos.CaseView updateNotes(Long boardCaseId, BoardDtos.NotesRequest r) {
        BoardCase bc = loadCase(boardCaseId);
        requireVersion(bc, r.version());
        if (bc.getStatus() == BoardCase.Status.DECIDED) {
            throw new BusinessRuleException("CASE_DECIDED", "The outcome is recorded; notes are closed.");
        }
        bc.setNotes(r.notes());
        bc.setNotesUpdatedById(currentUser.id());
        bc.setNotesUpdatedAt(clock.instant());
        audit.record("UPDATE", "BoardCase", bc.getId(), bc.getPatient().getId(), "discussion notes");
        boardCases.flush();
        return caseView(bc);
    }

    @Override
    @Transactional
    public BoardDtos.MeetingView start(Long meetingId) {
        TumourBoardMeeting m = load(meetingId);
        requireChair(m);
        if (m.getStatus() != TumourBoardMeeting.Status.SCHEDULED) {
            throw new ConflictException("ALREADY_STARTED", "This meeting has already started.");
        }
        m.setStatus(TumourBoardMeeting.Status.IN_PROGRESS);
        boardCases.findForMeeting(meetingId).stream().filter(bc -> bc.getStatus() == BoardCase.Status.UPCOMING).findFirst()
                .ifPresent(bc -> bc.setStatus(BoardCase.Status.NOW));
        audit.record("START", "TumourBoardMeeting", meetingId, null, null);
        return view(m, false);
    }

    @Override
    @Transactional
    public BoardDtos.MeetingView close(Long meetingId) {
        TumourBoardMeeting m = load(meetingId);
        requireChair(m);
        m.setStatus(TumourBoardMeeting.Status.CLOSED);
        long open = boardCases.findForMeeting(meetingId).stream().filter(bc -> bc.getStatus() != BoardCase.Status.DECIDED).count();
        audit.record("CLOSE", "TumourBoardMeeting", meetingId, null, open + " cases without outcome");
        return view(m, false);
    }

    // ------------------------------------------------------------------ outcome

    @Override
    @Transactional
    public BoardDtos.OutcomeResult recordOutcome(Long boardCaseId, BoardDtos.OutcomeRequest r) {
        BoardCase bc = loadCase(boardCaseId);
        TumourBoardMeeting m = bc.getMeeting();
        requireChair(m);
        requireVersion(bc, r.version());
        if (bc.getStatus() == BoardCase.Status.DECIDED) {
            throw new ConflictException("OUTCOME_RECORDED", "The outcome for this case is already recorded.");
        }
        Patient p = bc.getPatient();
        if (r.consensusSite() != null && r.consensusSite().impossibleFor(p.getSex())) {
            throw new BusinessRuleException("VALIDATION_FAILED", r.consensusSite().label() + " is not possible for this patient.", "consensusSite");
        }
        User chair = users.getReferenceById(currentUser.id());
        Instant now = clock.instant();
        bc.setConsensusSite(r.consensusSite());
        bc.setConsensusOther(r.consensusOther());
        bc.setPlan(r.plan());
        bc.setStatus(BoardCase.Status.DECIDED);
        bc.setOutcomeById(chair.getId());
        bc.setOutcomeAt(now);

        List<Long> taskIds = new ArrayList<>();
        if (r.actions() != null) {
            for (BoardDtos.ActionRequest a : r.actions()) {
                User owner = users.findById(a.ownerUserId()).filter(User::isEnabled)
                        .orElseThrow(() -> new BusinessRuleException("VALIDATION_FAILED", "Action owner not found", "actions"));
                Task t = notifications.createTask(owner, p, a.task().strip(), Task.Source.BOARD, "board-case:" + bc.getId(), a.dueDate());
                BoardAction action = new BoardAction();
                action.setBoardCase(bc);
                action.setTask(a.task().strip());
                action.setOwner(owner);
                action.setDueDate(a.dueDate());
                action.setTaskId(t.getId());
                bc.getActions().add(action);
                taskIds.add(t.getId());
            }
        }

        String consensus = r.consensusSite() != null ? r.consensusSite().label()
                : r.consensusOther() != null && !r.consensusOther().isBlank() ? r.consensusOther() : "No consensus on primary site";
        StringBuilder text = new StringBuilder("Tumour board ").append(m.getStartsAt().atZone(clock.getZone()).toLocalDate())
                .append(". Question: ").append(bc.getQuestion()).append("\nConsensus: ").append(consensus)
                .append("\nPlan: ").append(r.plan().label());
        if (r.summary() != null && !r.summary().isBlank()) text.append("\nDiscussion: ").append(r.summary().strip());
        if (!bc.getActions().isEmpty()) {
            text.append("\nActions:");
            bc.getActions().forEach(a -> text.append("\n- ").append(a.getTask()).append(" (").append(a.getOwner().getFullName())
                    .append(a.getDueDate() == null ? "" : ", due " + a.getDueDate()).append(')'));
        }
        text.append("\nChair: ").append(chair.getFullName());
        Note note = noteService.writeSigned(p, chair, Note.Type.BOARD_OUTCOME, Note.Origin.TUMOUR_BOARD, "Tumour board outcome", text.toString());
        bc.setOutcomeNoteId(note.getId());

        Long decisionId = null;
        if (bc.getCupCase() != null && r.consensusSite() != null) {
            CupCase c = bc.getCupCase();
            Optional<ReviewDecision> active = decisions.findActive(c.getId());
            ReviewDecision d = new ReviewDecision();
            d.setCupCase(c);
            d.setChoice(ReviewDecision.Choice.BOARD_CONSENSUS);
            d.setSite(r.consensusSite());
            d.setNextStep(r.plan().label());
            d.setReason("Tumour board consensus");
            d.setBoardCaseId(bc.getId());
            predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(c.getId()).ifPresent(pr -> {
                d.setPrediction(pr);
                d.setStage(pr.getStage());
                d.setModelVersion(pr.getModelVersion());
                d.setAiTop3(new ArrayList<>(pr.getTop3()));
                d.setSiteSet(new ArrayList<>(pr.getSiteSet()));
                d.setInputsSnapshot(pr.getInputsSnapshot());
                d.setInputsHash(pr.getInputsHash());
            });
            d.setSignedBy(chair);
            d.setSignedAt(now);
            d.setSupersedes(active.orElse(null));
            decisions.save(d);
            c.setStatus(CupCaseStatus.DECIDED);
            decisionId = d.getId();
            bc.setOutcomeDecisionId(decisionId);
            audit.record("SIGN_DECISION", "ReviewDecision", decisionId, p.getId(), "BOARD_CONSENSUS " + r.consensusSite());
        }

        Long carriedTo = null;
        if (r.plan() == BoardCase.Plan.FURTHER_WORKUP) {
            Optional<TumourBoardMeeting> nextMeeting = meetings.findFirstByStartsAtAfterOrderByStartsAtAsc(m.getEndsAt())
                    .filter(x -> x.getStatus() == TumourBoardMeeting.Status.SCHEDULED);
            if (nextMeeting.isPresent()) {
                BoardCase carried = newCase(nextMeeting.get(), p, bc.getQuestion(), bc.getAgendaTag(), bc.getKeyFindings(), null, bc.getId());
                boardCases.save(carried);
                carriedTo = carried.getId();
                audit.record("CARRY_FORWARD", "BoardCase", carried.getId(), p.getId(), "from board case " + bc.getId());
            }
        }

        notifications.notify(p.getLeadDoctor().getUser(), Notification.Type.BOARD_OUTCOME, p.getId(),
                "Tumour board outcome for %s (%s): %s. Plan: %s.".formatted(p.getFullName(), p.getMrn(), consensus, r.plan().label()),
                "/patients/" + p.getId());
        audit.record("BOARD_OUTCOME", "BoardCase", bc.getId(), p.getId(), consensus + "; " + r.plan() + "; " + taskIds.size() + " actions");

        // move the "now" marker to the next case
        boardCases.findForMeeting(m.getId()).stream().filter(x -> x.getStatus() == BoardCase.Status.UPCOMING).findFirst()
                .ifPresent(x -> x.setStatus(BoardCase.Status.NOW));
        boardCases.flush();
        return new BoardDtos.OutcomeResult(caseView(bc), note.getId(), decisionId, taskIds, carriedTo);
    }

    // ------------------------------------------------------------------ helpers

    private BoardDtos.MeetingView view(TumourBoardMeeting m, boolean auditView) {
        if (auditView) {
            audit.recordView("TumourBoardMeeting", m.getId(), null, null);
        }
        Long me = currentUser.id();
        return new BoardDtos.MeetingView(m.getId(), m.getStartsAt(), m.getEndsAt(), m.getRoom(), m.getVideoLink(),
                m.getChair().getId(), m.getChair().getFullName(), m.getStatus().name(), m.getChair().getId().equals(me),
                m.getAttendees().stream().map(a -> new BoardDtos.AttendeeView(a.getUser().getId(), a.getUser().getFullName(),
                        a.getSpecialty(), a.isChair())).toList(),
                m.getId() == null ? List.of() : boardCases.findForMeeting(m.getId()).stream().map(this::caseView).toList());
    }

    private BoardDtos.CaseView caseView(BoardCase bc) {
        Patient p = bc.getPatient();
        String modelVersion = bc.getCupCase() == null ? null
                : predictions.findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(bc.getCupCase().getId()).map(CupPrediction::getModelVersion).orElse(null);
        return new BoardDtos.CaseView(bc.getId(), bc.getOrderIndex(), bc.getSlotAt(), p.getId(), p.getFullName(), p.getMrn(),
                p.ageOn(LocalDate.now(clock)), p.getSex().letter(), bc.getQuestion(), bc.getAgendaTag(),
                bc.getPresentedBy() == null ? null : bc.getPresentedBy().getFullName(), bc.getKeyFindings(), bc.getAiSummary(),
                bc.getAiSummary() == null ? null : modelVersion, bc.getNotes(),
                bc.getConsensusSite() == null ? null : bc.getConsensusSite().name(),
                bc.getConsensusSite() == null ? null : bc.getConsensusSite().label(), bc.getConsensusOther(),
                bc.getPlan() == null ? null : bc.getPlan().name(), bc.getPlan() == null ? null : bc.getPlan().label(),
                bc.getStatus().name(),
                bc.getActions().stream().map(a -> new BoardDtos.ActionView(a.getId(), a.getTask(), a.getOwner().getId(),
                        a.getOwner().getFullName(), a.getDueDate(), a.getTaskId())).toList(),
                bc.getCarriedFromId(), bc.getVersion());
    }

    private void requireChair(TumourBoardMeeting m) {
        if (!m.getChair().getId().equals(currentUser.id())) {
            throw new ForbiddenOperationException("Only the chair can do this.");
        }
    }

    private static void requireVersion(BoardCase bc, Long version) {
        if (!Objects.equals(bc.getVersion(), version)) {
            throw ConflictException.stale("board case");
        }
    }

    private User doctorUser(Long userId, String field) {
        return users.findById(userId).filter(u -> u.getRole() == Role.DOCTOR && u.isEnabled())
                .orElseThrow(() -> new BusinessRuleException("VALIDATION_FAILED", "Choose an active doctor", field));
    }

    private TumourBoardMeeting load(Long id) {
        return meetings.findById(id).orElseThrow(() -> new NotFoundException("Tumour board meeting", id));
    }

    private BoardCase loadCase(Long id) {
        return boardCases.findById(id).orElseThrow(() -> new NotFoundException("Board case", id));
    }
}
