package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Problem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ProblemRepository extends JpaRepository<Problem, Long> {
    List<Problem> findByPatientIdOrderByActiveDescCreatedAtAsc(Long patientId);
}
