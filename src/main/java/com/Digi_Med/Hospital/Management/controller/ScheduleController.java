package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.ScheduleDtos;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AppointmentService;
import com.Digi_Med.Hospital.Management.services.ScheduleService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Screen 9: schedule, free slots, clinic list, booking. */
@RestController
@RequiredArgsConstructor
@Tag(name = "Schedule")
public class ScheduleController {

    private final ScheduleService scheduleService;
    private final AppointmentService appointmentService;
    private final CurrentUser currentUser;

    @GetMapping("/api/schedule")
    @Operation(summary = "A doctor's week (Sun-Thu). doctorId defaults to the signed-in doctor.")
    public ScheduleDtos.WeekView week(@RequestParam(required = false) Long doctorId,
                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStart) {
        return scheduleService.week(doctorId(doctorId), weekStart);
    }

    @GetMapping("/api/schedule/free-slots")
    public List<ScheduleDtos.FreeSlot> freeSlots(@RequestParam(required = false) Long doctorId,
                                                 @RequestParam Appointment.VisitType visitType,
                                                 @RequestParam(required = false) Instant from,
                                                 @RequestParam(defaultValue = "6") int limit) {
        return scheduleService.freeSlots(doctorId(doctorId), visitType, from, Math.max(1, Math.min(limit, 50)));
    }

    @GetMapping("/api/schedule/clinic")
    @Operation(summary = "Clinic list for one day, printable")
    public ScheduleDtos.ClinicList clinic(@RequestParam(required = false) Long doctorId,
                                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return scheduleService.clinicList(doctorId(doctorId), date);
    }

    @PostMapping("/api/schedule/blocks")
    @PreAuthorize("hasRole('ADMIN')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Add a session to a doctor's week (Fri/Sat become extra sessions)")
    public ScheduleDtos.BlockView addBlock(@Valid @RequestBody ScheduleDtos.BlockRequest request) {
        return scheduleService.addBlock(request);
    }

    @PostMapping("/api/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Book a free clinic slot (409 SLOT_TAKEN if someone else just took it)")
    public ScheduleDtos.AppointmentView book(@Valid @RequestBody ScheduleDtos.BookRequest request) {
        return appointmentService.book(request);
    }

    @PatchMapping("/api/appointments/{id}")
    @Operation(summary = "Reschedule and/or set status: checked_in, attended, dna, cancelled. Send the version you saw.")
    public ScheduleDtos.PatchResult patch(@PathVariable Long id, @Valid @RequestBody ScheduleDtos.PatchRequest request) {
        return appointmentService.patch(id, request);
    }

    @GetMapping("/api/appointments/{id}")
    public ScheduleDtos.AppointmentView get(@PathVariable Long id) {
        return appointmentService.get(id);
    }

    @GetMapping("/api/patients/{patientId}/appointments")
    public List<ScheduleDtos.AppointmentView> forPatient(@PathVariable Long patientId) {
        return appointmentService.forPatient(patientId);
    }

    private Long doctorId(Long requested) {
        return requested != null ? requested : currentUser.requireDoctorId();
    }
}
