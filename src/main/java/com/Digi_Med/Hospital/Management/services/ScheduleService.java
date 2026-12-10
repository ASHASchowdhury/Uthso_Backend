package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.ScheduleDtos;
import com.Digi_Med.Hospital.Management.models.Appointment;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public interface ScheduleService {

    /** Sun-Thu week (plus Fri/Sat when an admin opened an extra session). weekStart is moved back to Sunday. */
    ScheduleDtos.WeekView week(Long doctorId, LocalDate weekStart);

    /** Free slots of the visit length, only inside Clinic blocks, soonest first. */
    List<ScheduleDtos.FreeSlot> freeSlots(Long doctorId, Appointment.VisitType visitType, Instant from, int limit);

    ScheduleDtos.ClinicList clinicList(Long doctorId, LocalDate date);

    ScheduleDtos.BlockView addBlock(ScheduleDtos.BlockRequest request);
}
