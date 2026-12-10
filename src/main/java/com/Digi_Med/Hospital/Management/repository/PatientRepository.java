package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Patient;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PatientRepository extends JpaRepository<Patient, Long> {
    Optional<Patient> findByMrnIgnoreCase(String mrn);

    List<Patient> findByMobile(String mobile);

    List<Patient> findByNidHash(String nidHash);

    @Query("select p from Patient p where lower(p.fullName) = lower(:name) and p.dateOfBirth = :dob")
    List<Patient> findByNameAndDob(String name, LocalDate dob);

    @Query("select p from Patient p where lower(p.fullName) like lower(concat('%', :q, '%')) or p.mobile like concat('%', :q, '%') order by p.fullName")
    List<Patient> searchByNameOrMobile(String q, org.springframework.data.domain.Pageable page);

    List<Patient> findByConsentResearchTrue();

    @Query(value = "select nextval('patient_mrn_seq')", nativeQuery = true)
    long nextMrnNumber();
}
