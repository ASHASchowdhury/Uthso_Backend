package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.NgsReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface NgsReportRepository extends JpaRepository<NgsReport, Long> {
    List<NgsReport> findByPatientIdOrderByReportedAtDesc(Long patientId);

    @Query("""
            select r from NgsReport r join fetch r.patient p
            where r.reviewedAt is null and r.enteredInError = false and p.leadDoctor.id = :doctorId order by r.reportedAt""")
    List<NgsReport> findUnreviewedForDoctor(Long doctorId);
}
