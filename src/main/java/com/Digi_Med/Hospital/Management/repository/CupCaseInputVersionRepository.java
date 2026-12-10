package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.CupCaseInputVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface CupCaseInputVersionRepository extends JpaRepository<CupCaseInputVersion, Long> {

    Optional<CupCaseInputVersion> findByCupCaseIdAndVersionNo(Long caseId, int versionNo);

    @Query("select v from CupCaseInputVersion v join fetch v.createdBy where v.cupCase.id = :caseId order by v.versionNo desc")
    List<CupCaseInputVersion> findHistory(Long caseId);
}
