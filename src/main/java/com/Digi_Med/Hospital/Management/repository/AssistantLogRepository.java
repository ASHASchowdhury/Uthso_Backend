package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.AssistantLog;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AssistantLogRepository extends JpaRepository<AssistantLog, Long> {
    List<AssistantLog> findByPatientIdOrderByCreatedAtAsc(Long patientId);
}
