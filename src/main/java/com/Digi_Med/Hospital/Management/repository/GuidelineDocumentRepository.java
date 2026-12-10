package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.GuidelineDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface GuidelineDocumentRepository extends JpaRepository<GuidelineDocument, Long> {
    List<GuidelineDocument> findByApprovedTrue();

    Optional<GuidelineDocument> findByCode(String code);
}
