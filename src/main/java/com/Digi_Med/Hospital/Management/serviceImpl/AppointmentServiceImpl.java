package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.ScheduleDtos;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.Doctor;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.ScheduleBlock;
import com.Digi_Med.Hospital.Management.repository.AppointmentRepository;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.PatientRepository;
import com.Digi_Med.Hospital.Management.repository.ScheduleBlockRepository;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AppointmentService;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.ScheduleService;
import com.Digi_Med.Hospital.Management.services.SmsService;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.Year;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class AppointmentServiceImpl implements AppointmentService {

    private static final EnumSet<Appointment.Status> OCCUPYING =
            EnumSet.of(Appointment.Status.BOOKED, Appointment.Status.CHECKED_IN, Appointment.Status.SEEN);

    /** Friendly words the UI sends, mapped to statuses. */
    private static final Map<String, Appointment.Status> STATUS_ALIASES = Map.of(
            "attended", Appointment.Status.SEEN, "seen", Appointment.Status.SEEN,
            "dna", Appointment.Status.DNA, "did_not_attend", Appointment.Status.DNA,
            "cancelled", Appointment.Status.CANCELLED, "canceled", Appointment.Status.CANCELLED,
            "checked_in", Appointment.Status.CHECKED_IN, "check_in", Appointment.Status.CHECKED_IN,
            "booked", Appointment.Status.BOOKED);

    private final AppointmentRepository appointments;
    private final DoctorRepository doctors;
    private final PatientRepository patients;
    private final ScheduleBlockRepository blocks;
    private final ScheduleService scheduleService;
    private final SmsService smsService;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    @Override
    @Transactional
    public ScheduleDtos.AppointmentView book(ScheduleDtos.BookRequest r) {
        // serialise bookings per doctor: the second of two concurrent bookings waits here, then sees the first
        Doctor doctor = doctors.lockById(r.doctorId()).orElseThrow(() -> new NotFoundException("Doctor", r.doctorId()));
        if (!doctor.isActive()) {
            throw new BusinessRuleException("DOCTOR_INACTIVE", "This doctor is not taking appointments.", "doctorId");
        }
        Patient patient = patients.findById(r.patientId()).orElseThrow(() -> new NotFoundException("Patient", r.patientId()));
        Instant start = r.start();
        Instant end = start.plus(Duration.ofMinutes(r.visitType().minutes()));
        requireBookable(doctor.getId(), start, end, null);

        Appointment a = new Appointment();
        a.setPatient(patient);
        a.setDoctor(doctor);
        a.setStartAt(start);
        a.setEndAt(end);
        a.setVisitType(r.visitType());
        a.setReason(r.reason());
        a.setSmsRequested(r.sms());
        a.setBookedById(currentUser.id());
        a.setAppointmentNumber("APT-" + Year.now(clock) + "-" + String.format("%05d", appointments.nextNumber()));
        try {
            appointments.saveAndFlush(a);
        } catch (DataIntegrityViolationException e) {
            // Postgres exclusion constraint: last line of defence against double booking
            throw slotTaken();
        }
        audit.record("BOOK", "Appointment", a.getId(), patient.getId(),
                a.getAppointmentNumber() + " " + r.visitType() + " with doctor " + doctor.getId());
        if (r.sms()) {
            a.setSmsSent(smsService.sendAppointment(a, false));
        }
        return ScheduleMapper.appointment(a);
    }

    @Override
    @Transactional
    public ScheduleDtos.PatchResult patch(Long appointmentId, ScheduleDtos.PatchRequest r) {
        Appointment a = appointments.findById(appointmentId).orElseThrow(() -> new NotFoundException("Appointment", appointmentId));
        if (!Objects.equals(a.getVersion(), r.version())) {
            throw ConflictException.stale("appointment");
        }
        if (r.start() == null && r.status() == null) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Nothing to change: give start and/or status");
        }
        boolean rebookOffered = false;
        List<ScheduleDtos.FreeSlot> rebookSlots = List.of();

        if (r.start() != null && !r.start().equals(a.getStartAt())) {
            if (a.getStatus() != Appointment.Status.BOOKED) {
                throw new BusinessRuleException("NOT_RESCHEDULABLE", "Only booked appointments can be moved.");
            }
            doctors.lockById(a.getDoctor().getId());
            Instant end = r.start().plus(Duration.ofMinutes(a.getVisitType().minutes()));
            requireBookable(a.getDoctor().getId(), r.start(), end, a.getId());
            Instant before = a.getStartAt();
            a.setStartAt(r.start());
            a.setEndAt(end);
            a.setReminderSentAt(null);
            audit.record("RESCHEDULE", "Appointment", a.getId(), a.getPatient().getId(), before + " -> " + r.start());
            if (Boolean.TRUE.equals(r.sms()) || (r.sms() == null && a.isSmsRequested())) {
                a.setSmsSent(smsService.sendAppointment(a, false));
            }
        }

        if (r.status() != null) {
            Appointment.Status next = parseStatus(r.status());
            Appointment.Status current = a.getStatus();
            if (next != current) {
                requireTransition(current, next);
                a.setStatus(next);
                if (next == Appointment.Status.CHECKED_IN) {
                    a.setCheckedInAt(clock.instant());
                }
                audit.record("STATUS", "Appointment", a.getId(), a.getPatient().getId(), current + " -> " + next);
                if (next == Appointment.Status.DNA) {
                    // offer the next free slot of the same visit type
                    rebookOffered = true;
                    rebookSlots = scheduleService.freeSlots(a.getDoctor().getId(), a.getVisitType(), clock.instant(), 3);
                }
            }
        }
        appointments.flush();
        return new ScheduleDtos.PatchResult(ScheduleMapper.appointment(a), rebookOffered, rebookSlots);
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleDtos.AppointmentView get(Long appointmentId) {
        Appointment a = appointments.findById(appointmentId).orElseThrow(() -> new NotFoundException("Appointment", appointmentId));
        audit.recordView("Appointment", appointmentId, a.getPatient().getId(), null);
        return ScheduleMapper.appointment(a);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleDtos.AppointmentView> forPatient(Long patientId) {
        patients.findById(patientId).orElseThrow(() -> new NotFoundException("Patient", patientId));
        audit.recordView("PatientAppointments", patientId, patientId, null);
        return appointments.findForPatient(patientId).stream().map(ScheduleMapper::appointment).toList();
    }

    /** Slot must sit wholly inside one Clinic block, on the 15-minute grid, in the future, and be free. */
    private void requireBookable(Long doctorId, Instant start, Instant end, Long excludeId) {
        if (start.isBefore(clock.instant())) {
            throw new BusinessRuleException("SLOT_IN_PAST", "Choose a time in the future.", "start");
        }
        boolean insideClinic = blocks.findForDoctorBetween(doctorId, start, end).stream()
                .anyMatch(b -> b.getType() == ScheduleBlock.Type.CLINIC && !b.getStartAt().isAfter(start) && !b.getEndAt().isBefore(end)
                        && Duration.between(b.getStartAt(), start).toMinutes() % ScheduleServiceImpl.SLOT_STEP.toMinutes() == 0);
        if (!insideClinic) {
            throw new BusinessRuleException("NOT_A_CLINIC_SLOT", "Appointments can only be booked into a clinic session slot.", "start");
        }
        if (appointments.overlaps(doctorId, start, end, OCCUPYING, excludeId)) {
            throw slotTaken();
        }
    }

    private static ConflictException slotTaken() {
        return new ConflictException("SLOT_TAKEN", "That slot was just taken. Choose another time.");
    }

    static Appointment.Status parseStatus(String s) {
        String key = s.trim().toLowerCase(Locale.ROOT).replace('-', '_').replace(' ', '_');
        Appointment.Status st = STATUS_ALIASES.get(key);
        if (st == null) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Unknown status: " + s, "status");
        }
        return st;
    }

    private static void requireTransition(Appointment.Status from, Appointment.Status to) {
        boolean ok = switch (from) {
            case BOOKED -> to == Appointment.Status.CHECKED_IN || to == Appointment.Status.SEEN
                    || to == Appointment.Status.DNA || to == Appointment.Status.CANCELLED;
            case CHECKED_IN -> to == Appointment.Status.SEEN || to == Appointment.Status.BOOKED;
            case DNA -> to == Appointment.Status.BOOKED; // marked DNA by mistake
            case SEEN, CANCELLED -> false;
        };
        if (!ok) {
            throw new BusinessRuleException("INVALID_TRANSITION", "Cannot change " + from.label() + " to " + to.label() + ".", "status");
        }
    }
}
