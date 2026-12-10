package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.ScheduleBlock;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/** Schedule (screen 9) and appointments. */
public final class ScheduleDtos {

    private ScheduleDtos() {
    }

    public record Day(LocalDate date, String label, boolean open) { }

    public record BlockView(Long id, String type, String typeLabel, String title, Instant start, Instant end,
                            String location, int booked, boolean bookable, boolean extraSession) { }

    public record AppointmentView(Long id, String appointmentNumber, Long patientId, String patientName, String mrn,
                                  Long doctorId, String doctorName, Instant start, Instant end, String visitType,
                                  String visitTypeLabel, int minutes, String status, String statusLabel, String reason,
                                  boolean smsSent, Long version) { }

    public record Stats(long clinicPatients, long newReferrals, long didNotAttend) { }

    public record LegendItem(String type, String label) { }

    public record WeekView(Long doctorId, String doctorName, LocalDate weekStart, LocalDate weekEnd, List<Day> days,
                           List<BlockView> blocks, List<AppointmentView> appointments, Stats stats, List<LegendItem> legend) { }

    public record FreeSlot(Instant start, Instant end, String label) { }

    public record ClinicRow(AppointmentView appointment, String diagnosis, boolean highlighted) { }

    public record ClinicList(LocalDate date, Long doctorId, int patients, int seen, List<ClinicRow> rows) { }

    public record BookRequest(@NotNull Long patientId, @NotNull Long doctorId, @NotNull Instant start,
                              @NotNull Appointment.VisitType visitType, boolean sms, @Size(max = 300) String reason) { }

    /**
     * Reschedule (start) and/or change status. status accepts BOOKED, CHECKED_IN, SEEN (or "attended"),
     * DNA (or "dna"), CANCELLED (or "cancelled"). version is the appointment version the client saw.
     */
    public record PatchRequest(Instant start, String status, @NotNull Long version, Boolean sms) { }

    public record PatchResult(AppointmentView appointment, boolean rebookOffered, List<FreeSlot> rebookSlots) { }

    public record BlockRequest(@NotNull Long doctorId, @NotNull LocalDate date, @NotNull LocalTime startTime,
                               @NotNull LocalTime endTime, @NotNull ScheduleBlock.Type type,
                               @NotBlank @Size(max = 200) String title, @Size(max = 200) String location) { }
}
