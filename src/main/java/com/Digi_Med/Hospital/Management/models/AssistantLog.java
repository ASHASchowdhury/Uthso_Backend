package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** Every Ask Utsho question and answer with the sources used. */
@Entity
@Immutable
@Table(name = "assistant_logs")
@Getter
@Setter
@NoArgsConstructor
public class AssistantLog {

    public enum Kind { BRIEF, ASK, SYMPTOM, EXPLAIN }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long patientId;

    @Column(nullable = false)
    private Long userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Kind kind;

    @Column(length = 5000)
    private String question;

    @Column(length = 20000)
    private String answer;

    /** JSON list of citations shown. */
    @Column(length = 10000)
    private String citations;

    /** JSON list of every source retrieved. */
    @Column(length = 20000)
    private String sourcesUsed;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
}
