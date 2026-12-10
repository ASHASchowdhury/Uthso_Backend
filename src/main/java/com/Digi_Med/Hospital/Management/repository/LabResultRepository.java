package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.LabResult;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface LabResultRepository extends JpaRepository<LabResult, Long> {

    List<LabResult> findByPatientIdOrderByReportedAtDesc(Long patientId);

    List<LabResult> findByPatientIdAndTestNameIgnoreCaseOrderByReportedAtAsc(Long patientId, String testName);

    @Query("""
            select l from LabResult l join fetch l.patient p
            where l.critical = true and l.acknowledgedAt is null and l.enteredInError = false
              and p.leadDoctor.id = :doctorId order by l.reportedAt""")
    List<LabResult> findUnacknowledgedCriticalForDoctor(Long doctorId);

    @Query("""
            select l from LabResult l join fetch l.patient p join fetch p.leadDoctor
            where l.critical = true and l.acknowledgedAt is null and l.escalatedAt is null
              and l.enteredInError = false and l.reportedAt < :before""")
    List<LabResult> findCriticalToEscalate(Instant before);

    @Query("""
            select l from LabResult l join fetch l.patient p
            where l.reviewedAt is null and l.critical = false and l.enteredInError = false
              and p.leadDoctor.id = :doctorId order by l.reportedAt""")
    List<LabResult> findUnreviewedForDoctor(Long doctorId);

    @Query("""
            select distinct l.patient.id from LabResult l
            where l.critical = true and l.acknowledgedAt is null and l.enteredInError = false and l.patient.id in :ids""")
    List<Long> patientsWithCritical(Collection<Long> ids);
}
