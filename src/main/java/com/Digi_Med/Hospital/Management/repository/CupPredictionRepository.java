package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.CupPrediction;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CupPredictionRepository extends JpaRepository<CupPrediction, Long> {

    List<CupPrediction> findByCupCaseIdOrderByCreatedAtAsc(Long caseId);

    Optional<CupPrediction> findFirstByCupCaseIdOrderByCreatedAtDescIdDesc(Long caseId);

    @Query("""
            select p from CupPrediction p join fetch p.cupCase c join fetch c.patient join fetch p.runBy
            where p.createdAt >= :from and p.createdAt < :to order by p.createdAt""")
    List<CupPrediction> findBetween(Instant from, Instant to);

    @Query("select count(p) from CupPrediction p where p.createdAt >= :from and p.createdAt < :to and (:userId is null or p.runBy.id = :userId)")
    long countBetween(Instant from, Instant to, Long userId);
}
