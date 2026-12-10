package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Medication;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface MedicationRepository extends JpaRepository<Medication, Long> {
    List<Medication> findByPatientIdOrderByActiveDescCreatedAtAsc(Long patientId);
}
