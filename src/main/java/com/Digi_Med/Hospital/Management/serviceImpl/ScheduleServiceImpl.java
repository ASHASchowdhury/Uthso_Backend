package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.ScheduleDtos;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.Doctor;
import com.Digi_Med.Hospital.Management.models.ScheduleBlock;
import com.Digi_Med.Hospital.Management.repository.AppointmentRepository;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.ScheduleBlockRepository;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.ScheduleService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.format.TextStyle;
import java.time.temporal.TemporalAdjusters;
import java.util.*;

@Service
@RequiredArgsConstructor
public class ScheduleServiceImpl implements ScheduleService {

    static final Duration SLOT_STEP = Duration.ofMinutes(15);
    static final int SEARCH_DAYS = 28;
    private static final EnumSet<Appointment.Status> OCCUPYING =
            EnumSet.of(Appointment.Status.BOOKED, Appointment.Status.CHECKED_IN, Appointment.Status.SEEN);

    private final DoctorRepository doctors;
    private final ScheduleBlockRepository blocks;
    private final AppointmentRepository appointments;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    @Override
    @Transactional(readOnly = true)
    public ScheduleDtos.WeekView week(Long doctorId, LocalDate weekStart) {
        Doctor doctor = doctor(doctorId);
        ZoneId zone = clock.getZone();
        LocalDate start = (weekStart == null ? LocalDate.now(clock) : weekStart).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        LocalDate endExclusive = start.plusDays(7);
        Instant from = start.atStartOfDay(zone).toInstant();
        Instant to = endExclusive.atStartOfDay(zone).toInstant();

        List<ScheduleBlock> weekBlocks = blocks.findForDoctorBetween(doctorId, from, to);
        List<Appointment> weekAppts = appointments.findForDoctorBetween(doctorId, from, to);

        Set<LocalDate> extraDays = new HashSet<>();
        weekBlocks.forEach(b -> extraDays.add(b.getStartAt().atZone(zone).toLocalDate()));
        List<ScheduleDtos.Day> days = new ArrayList<>();
        for (LocalDate d = start; d.isBefore(endExclusive); d = d.plusDays(1)) {
            boolean weekend = d.getDayOfWeek() == DayOfWeek.FRIDAY || d.getDayOfWeek() == DayOfWeek.SATURDAY;
            if (!weekend || extraDays.contains(d)) {
                days.add(new ScheduleDtos.Day(d, d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH) + " " + d.getDayOfMonth(),
                        !weekend || extraDays.contains(d)));
            }
        }
        List<ScheduleDtos.BlockView> blockViews = weekBlocks.stream().map(b -> ScheduleMapper.block(b, (int) weekAppts.stream()
                .filter(a -> OCCUPYING.contains(a.getStatus()) && !a.getStartAt().isBefore(b.getStartAt()) && a.getStartAt().isBefore(b.getEndAt()))
                .count())).toList();
        long clinicPatients = weekAppts.stream().filter(a -> OCCUPYING.contains(a.getStatus()) || a.getStatus() == Appointment.Status.DNA).count();
        long newReferrals = weekAppts.stream().filter(a -> a.getVisitType() == Appointment.VisitType.NEW_CONSULTATION
                && a.getStatus() != Appointment.Status.CANCELLED).count();
        long dna = weekAppts.stream().filter(a -> a.getStatus() == Appointment.Status.DNA).count();
        return new ScheduleDtos.WeekView(doctorId, doctor.getFullName(), start, start.plusDays(4), days, blockViews,
                weekAppts.stream().map(ScheduleMapper::appointment).toList(),
                new ScheduleDtos.Stats(clinicPatients, newReferrals, dna),
                Arrays.stream(ScheduleBlock.Type.values()).map(t -> new ScheduleDtos.LegendItem(t.name(), t.label())).toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleDtos.FreeSlot> freeSlots(Long doctorId, Appointment.VisitType visitType, Instant from, int limit) {
        doctor(doctorId);
        Instant now = clock.instant();
        Instant start = from == null || from.isBefore(now) ? now : from;
        Instant end = start.plus(Duration.ofDays(SEARCH_DAYS));
        Duration length = Duration.ofMinutes(visitType.minutes());
        List<Appointment> taken = appointments.findForDoctorBetween(doctorId, start.minus(Duration.ofHours(12)), end).stream()
                .filter(a -> OCCUPYING.contains(a.getStatus())).toList();
        List<ScheduleDtos.FreeSlot> out = new ArrayList<>();
        for (ScheduleBlock b : blocks.findForDoctorBetween(doctorId, start, end)) {
            if (b.getType() != ScheduleBlock.Type.CLINIC) {
                continue;
            }
            for (Instant s = b.getStartAt(); !s.plus(length).isAfter(b.getEndAt()); s = s.plus(SLOT_STEP)) {
                Instant e = s.plus(length);
                Instant slotStart = s;
                if (slotStart.isBefore(start)) {
                    continue;
                }
                boolean clash = taken.stream().anyMatch(a -> a.getStartAt().isBefore(e) && a.getEndAt().isAfter(slotStart));
                if (!clash) {
                    out.add(ScheduleMapper.slot(slotStart, e, clock.getZone()));
                    if (out.size() >= limit) {
                        return out;
                    }
                }
            }
        }
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleDtos.ClinicList clinicList(Long doctorId, LocalDate date) {
        doctor(doctorId);
        LocalDate day = date == null ? LocalDate.now(clock) : date;
        ZoneId zone = clock.getZone();
        List<Appointment> list = appointments.findForDoctorBetween(doctorId, day.atStartOfDay(zone).toInstant(),
                day.plusDays(1).atStartOfDay(zone).toInstant()).stream().filter(a -> a.getStatus() != Appointment.Status.CANCELLED).toList();
        audit.recordView("ClinicList", doctorId + ":" + day, null, null);
        boolean clinical = currentUser.isClinical();
        List<ScheduleDtos.ClinicRow> rows = list.stream().map(a -> new ScheduleDtos.ClinicRow(ScheduleMapper.appointment(a),
                clinical ? a.getPatient().getDiagnosis() : null, a.getStatus() == Appointment.Status.CHECKED_IN)).toList();
        int seen = (int) list.stream().filter(a -> a.getStatus() == Appointment.Status.SEEN).count();
        return new ScheduleDtos.ClinicList(day, doctorId, list.size(), seen, rows);
    }

    @Override
    @Transactional
    public ScheduleDtos.BlockView addBlock(ScheduleDtos.BlockRequest r) {
        Doctor doctor = doctor(r.doctorId());
        if (!r.endTime().isAfter(r.startTime())) {
            throw new BusinessRuleException("VALIDATION_FAILED", "End time must be after start time", "endTime");
        }
        ZoneId zone = clock.getZone();
        Instant start = r.date().atTime(r.startTime()).atZone(zone).toInstant();
        Instant end = r.date().atTime(r.endTime()).atZone(zone).toInstant();
        boolean weekend = r.date().getDayOfWeek() == DayOfWeek.FRIDAY || r.date().getDayOfWeek() == DayOfWeek.SATURDAY;
        if (blocks.findForDoctorBetween(doctor.getId(), start, end).stream().findAny().isPresent()) {
            throw new BusinessRuleException("BLOCK_OVERLAP", "This overlaps another session in the doctor's week.");
        }
        ScheduleBlock b = new ScheduleBlock();
        b.setDoctor(doctor);
        b.setStartAt(start);
        b.setEndAt(end);
        b.setType(r.type());
        b.setTitle(r.title().trim());
        b.setLocation(r.location());
        b.setExtraSession(weekend);
        blocks.save(b);
        audit.record("CREATE", "ScheduleBlock", b.getId(), null, r.type() + " " + r.date() + (weekend ? " (extra session)" : ""));
        return ScheduleMapper.block(b, 0);
    }

    private Doctor doctor(Long id) {
        return doctors.findById(id).orElseThrow(() -> new NotFoundException("Doctor", id));
    }
}
