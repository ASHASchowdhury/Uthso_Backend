package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.ReviewDecision;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface ReviewDecisionRepository extends JpaRepository<ReviewDecision, Long> {

    @Query("select d from ReviewDecision d join fetch d.signedBy where d.cupCase.id = :caseId order by d.signedAt, d.id")
    List<ReviewDecision> findForCase(Long caseId);

    /** The active decision: the one no later decision supersedes. */
    @Query("""
            select d from ReviewDecision d join fetch d.signedBy where d.cupCase.id = :caseId
              and not exists (select 1 from ReviewDecision s where s.supersedes = d)""")
    Optional<ReviewDecision> findActive(Long caseId);

    @Query("""
            select d from ReviewDecision d join fetch d.cupCase c join fetch c.patient join fetch d.signedBy
            where d.signedAt >= :from and d.signedAt < :to and (:userId is null or d.signedBy.id = :userId)
            order by d.signedAt""")
    List<ReviewDecision> findSignedBetween(Instant from, Instant to, Long userId);
}
