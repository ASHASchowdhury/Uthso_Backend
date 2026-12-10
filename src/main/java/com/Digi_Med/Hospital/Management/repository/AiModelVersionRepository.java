package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.AiModelVersion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface AiModelVersionRepository extends JpaRepository<AiModelVersion, Long> {
    Optional<AiModelVersion> findByVersion(String version);

    Optional<AiModelVersion> findFirstByActiveTrue();

    List<AiModelVersion> findAllByOrderByReleasedAtDesc();

    @Modifying
    @Query("update AiModelVersion v set v.active = false where v.active = true")
    void deactivateAll();
}
