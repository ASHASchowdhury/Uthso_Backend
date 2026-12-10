package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** Append-only audit log (who, what, when). No foreign keys, so it outlives anything it mentions. */
@Entity
@Immutable
@Table(name = "audit_events")
@Getter
@Setter
@NoArgsConstructor
public class AuditEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long userId;

    @Column(length = 160)
    private String username;

    @Column(length = 20)
    private String role;

    @Column(nullable = false, length = 40)
    private String action;

    @Column(nullable = false, length = 60)
    private String entityType;

    @Column(length = 60)
    private String entityId;

    private Long patientId;

    @Column(nullable = false)
    private Instant at;

    @Column(length = 5000)
    private String details;

    @Column(length = 64)
    private String ip;
}
