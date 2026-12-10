package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * One CUP origin work-up for a patient. Inputs are versioned (see CupCaseInputVersion);
 * the model only runs on the version the doctor confirmed.
 */
@Entity
@Table(name = "cup_cases")
@Getter
@Setter
@NoArgsConstructor
public class CupCase extends BaseEntity {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CupCaseStatus status = CupCaseStatus.EXTRACTED;

    /** Number of the latest saved input version. */
    @Column(nullable = false)
    private int currentInputVersion;

    /** Unsaved "Save draft" edits (JSON of CupInputs), not used by any run. */
    @Column(length = 100000)
    private String draftInputs;

    private Long draftSavedById;

    private Instant draftSavedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "confirmed_by_id")
    private User confirmedBy;

    private Instant confirmedAt;

    /** Input version the doctor checked; null after any later change. */
    private Integer confirmedInputVersion;

    /** A run exists but inputs changed after it: "Out of date: re-run". */
    @Column(nullable = false)
    private boolean outOfDate;

    /** NGS arrived after a Stage 1 decision: Stage 2 re-run offered. */
    @Column(name = "stage2_rerun_offered", nullable = false)
    private boolean stage2RerunOffered;

    @Version
    @Column(nullable = false)
    private Long version;

    public boolean isConfirmedForCurrentInputs() {
        return confirmedInputVersion != null && confirmedInputVersion == currentInputVersion;
    }
}
