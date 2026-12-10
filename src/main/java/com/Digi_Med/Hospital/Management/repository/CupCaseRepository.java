package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.CupCase;
import com.Digi_Med.Hospital.Management.models.CupCaseStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface CupCaseRepository extends JpaRepository<CupCase, Long> {

    Optional<CupCase> findFirstByPatientIdOrderByCreatedAtDesc(Long patientId);

    List<CupCase> findByPatientIdOrderByCreatedAtAsc(Long patientId);

    @Query("""
            select c from CupCase c join fetch c.patient p
            where c.status in :statuses and p.leadDoctor.id = :doctorId order by c.updatedAt""")
    List<CupCase> findForLeadDoctor(Long doctorId, Collection<CupCaseStatus> statuses);

    @Query("select c.patient.id from CupCase c where c.status = 'RUN' and c.patient.id in :ids")
    List<Long> patientsAwaitingDecision(Collection<Long> ids);
}
