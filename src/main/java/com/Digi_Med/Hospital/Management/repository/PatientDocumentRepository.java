package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.PatientDocument;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PatientDocumentRepository extends JpaRepository<PatientDocument, Long> {
    List<PatientDocument> findByPatientIdOrderByCreatedAtDesc(Long patientId);
}
