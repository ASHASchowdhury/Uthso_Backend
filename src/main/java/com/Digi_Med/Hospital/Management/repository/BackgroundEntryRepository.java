package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.BackgroundEntry;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BackgroundEntryRepository extends JpaRepository<BackgroundEntry, Long> {
    List<BackgroundEntry> findByPatientId(Long patientId);

    Optional<BackgroundEntry> findByPatientIdAndSection(Long patientId, BackgroundEntry.Section section);
}
