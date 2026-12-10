package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.ScheduleDtos;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.ScheduleBlock;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

final class ScheduleMapper {

    private static final DateTimeFormatter SLOT = DateTimeFormatter.ofPattern("EEE d · HH:mm", Locale.ENGLISH);

    private ScheduleMapper() {
    }

    static ScheduleDtos.AppointmentView appointment(Appointment a) {
        return new ScheduleDtos.AppointmentView(a.getId(), a.getAppointmentNumber(), a.getPatient().getId(),
                a.getPatient().getFullName(), a.getPatient().getMrn(), a.getDoctor().getId(), a.getDoctor().getFullName(),
                a.getStartAt(), a.getEndAt(), a.getVisitType().name(), a.getVisitType().label(), a.getVisitType().minutes(),
                a.getStatus().name(), a.getStatus().label(), a.getReason(), a.isSmsSent(), a.getVersion());
    }

    static ScheduleDtos.BlockView block(ScheduleBlock b, int booked) {
        return new ScheduleDtos.BlockView(b.getId(), b.getType().name(), b.getType().label(), b.getTitle(), b.getStartAt(),
                b.getEndAt(), b.getLocation(), booked, b.getType() == ScheduleBlock.Type.CLINIC, b.isExtraSession());
    }

    /** "Thu 10 · 11:30" */
    static ScheduleDtos.FreeSlot slot(Instant start, Instant end, ZoneId zone) {
        return new ScheduleDtos.FreeSlot(start, end, SLOT.format(start.atZone(zone)));
    }
}
