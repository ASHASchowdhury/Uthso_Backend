package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.ClinicalOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ClinicalOrderRepository extends JpaRepository<ClinicalOrder, Long> {
    List<ClinicalOrder> findByPatientIdOrderByCreatedAtDesc(Long patientId);
}
