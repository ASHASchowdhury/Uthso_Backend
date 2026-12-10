package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Appointment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long> {

    @Query("""
            select a from Appointment a join fetch a.patient p
            where a.doctor.id = :doctorId and a.startAt >= :from and a.startAt < :to
            order by a.startAt""")
    List<Appointment> findForDoctorBetween(Long doctorId, Instant from, Instant to);

    @Query("""
            select count(a) > 0 from Appointment a
            where a.doctor.id = :doctorId and a.status in :statuses
              and a.startAt < :end and a.endAt > :start and (:excludeId is null or a.id <> :excludeId)""")
    boolean overlaps(Long doctorId, Instant start, Instant end, Collection<Appointment.Status> statuses, Long excludeId);

    @Query("""
            select a from Appointment a join fetch a.doctor d join fetch d.user
            where a.patient.id = :patientId order by a.startAt""")
    List<Appointment> findForPatient(Long patientId);

    @Query("""
            select a from Appointment a join fetch a.patient join fetch a.doctor
            where a.startAt >= :from and a.startAt < :to and a.status = 'BOOKED' and a.reminderSentAt is null""")
    List<Appointment> findNeedingReminder(Instant from, Instant to);

    @Query("""
            select count(a) from Appointment a where a.doctor.id = :doctorId and a.status = :status
              and a.startAt >= :from and a.startAt < :to""")
    long countByStatus(Long doctorId, Appointment.Status status, Instant from, Instant to);

    @Query(value = "select nextval('appointment_no_seq')", nativeQuery = true)
    long nextNumber();
}
