package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** Append-only history of a case's model inputs. The original extraction stays viewable. */
@Entity
@Immutable
@Table(name = "cup_case_inputs", uniqueConstraints = @UniqueConstraint(columnNames = {"case_id", "version_no"}))
@Getter
@Setter
@NoArgsConstructor
public class CupCaseInputVersion {

    public enum Origin { EXTRACTED, CORRECTED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "case_id", nullable = false)
    private CupCase cupCase;

    @Column(nullable = false)
    private int versionNo;

    /** JSON of CupInputs incl. source refs. */
    @Column(nullable = false, length = 100000)
    private String inputsJson;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Origin origin;

    /** JSON list of human-readable changes, e.g. "CK20: Pos -> Neg". */
    @Column(length = 5000)
    private String changes;

    @Column(length = 500)
    private String reason;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "created_by_id", nullable = false)
    private User createdBy;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;
}
