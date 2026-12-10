package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/**
 * A fact in the patient's record. Never deleted: a wrong entry is marked "entered in error"
 * with a reason and stays visible (struck through) for audit.
 */
@MappedSuperclass
@Getter
@Setter
public abstract class ClinicalRecord extends BaseEntity {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    /** Where the fact came from, e.g. "DigiMed lab" or "District Hospital (outside report)". */
    @Column(length = 200)
    private String source;

    @Column(nullable = false)
    private boolean enteredInError;

    @Column(length = 500)
    private String errorReason;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "error_by_id")
    private User errorBy;

    private Instant errorAt;
}
