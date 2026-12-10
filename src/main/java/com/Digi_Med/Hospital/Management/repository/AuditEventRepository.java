package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.AuditEvent;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import java.time.Instant;
import java.util.List;

/** Insert and read only: no update or delete methods are exposed. */
public interface AuditEventRepository extends Repository<AuditEvent, Long> {
    AuditEvent save(AuditEvent event);

    List<AuditEvent> findByEntityTypeAndEntityIdOrderByAtAsc(String entityType, String entityId);

    List<AuditEvent> findByPatientIdOrderByAtAsc(Long patientId);

    List<AuditEvent> findByActionOrderByAtAsc(String action);

    long count();

    @Query(value = """
            select e from AuditEvent e
            where (:patientId is null or e.patientId = :patientId) and (:userId is null or e.userId = :userId)
              and (:action is null or e.action = :action) and e.at >= :from and e.at < :to
            order by e.at desc, e.id desc""",
            countQuery = """
            select count(e) from AuditEvent e
            where (:patientId is null or e.patientId = :patientId) and (:userId is null or e.userId = :userId)
              and (:action is null or e.action = :action) and e.at >= :from and e.at < :to""")
    Page<AuditEvent> search(Long patientId, Long userId, String action, Instant from, Instant to, Pageable pageable);
}
