package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.PathologyReport;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface PathologyReportRepository extends JpaRepository<PathologyReport, Long> {

    @EntityGraph(attributePaths = "ihcResults")
    List<PathologyReport> findByPatientIdOrderByReportedAtDesc(Long patientId);

    @Query("""
            select r from PathologyReport r join fetch r.patient p
            where r.reviewedAt is null and r.enteredInError = false and p.leadDoctor.id = :doctorId order by r.reportedAt""")
    List<PathologyReport> findUnreviewedForDoctor(Long doctorId);
}
