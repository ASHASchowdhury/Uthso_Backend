package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.models.Appointment;

/** Appointment SMS in the patient's language. Never includes a diagnosis: only date, time, place and doctor. */
public interface SmsService {

    String appointmentText(Appointment appointment, boolean reminder);

    /** Sends if the patient consented to SMS; returns whether it was sent. */
    boolean sendAppointment(Appointment appointment, boolean reminder);
}
