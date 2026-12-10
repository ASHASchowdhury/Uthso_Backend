package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.ScheduleDtos;

import java.util.List;

public interface AppointmentService {

    /** Books into a free Clinic slot. A concurrent booking of the same slot gets 409 SLOT_TAKEN. */
    ScheduleDtos.AppointmentView book(ScheduleDtos.BookRequest request);

    /** Reschedule (staff) and/or change status (check-in, seen, did not attend, cancelled). */
    ScheduleDtos.PatchResult patch(Long appointmentId, ScheduleDtos.PatchRequest request);

    ScheduleDtos.AppointmentView get(Long appointmentId);

    List<ScheduleDtos.AppointmentView> forPatient(Long patientId);
}
