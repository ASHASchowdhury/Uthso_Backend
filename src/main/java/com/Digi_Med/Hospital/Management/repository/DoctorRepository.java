package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Doctor;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface DoctorRepository extends JpaRepository<Doctor, Long> {
    Optional<Doctor> findByLicenseNumber(String licenseNumber);

    Optional<Doctor> findByUserId(Long userId);

    @Query("select d from Doctor d join fetch d.user where d.status = 'ACTIVE' order by d.lastName, d.firstName")
    List<Doctor> findActiveWithUser();

    List<Doctor> findByUnitAndUnitHeadTrue(String unit);

    List<Doctor> findByUnitHeadTrue();

    /** Serialises bookings per doctor so two staff cannot take the same slot. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Doctor d where d.id = :id")
    Optional<Doctor> lockById(Long id);
}
