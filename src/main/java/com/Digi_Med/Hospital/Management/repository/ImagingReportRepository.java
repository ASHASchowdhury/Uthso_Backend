package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.ImagingReport;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface ImagingReportRepository extends JpaRepository<ImagingReport, Long> {
    List<ImagingReport> findByPatientIdOrderByReportedAtDesc(Long patientId);

    @Query("""
            select r from ImagingReport r join fetch r.patient p
            where r.reviewedAt is null and r.enteredInError = false and p.leadDoctor.id = :doctorId order by r.reportedAt""")
    List<ImagingReport> findUnreviewedForDoctor(Long doctorId);
}
