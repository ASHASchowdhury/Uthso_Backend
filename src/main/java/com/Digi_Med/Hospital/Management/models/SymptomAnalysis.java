package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Stored result of an Ask Utsho symptom check (suggestions only, never a diagnosis). */
@Entity
@Table(name = "symptom_analyses")
@Getter
@Setter
@NoArgsConstructor
public class SymptomAnalysis extends BaseEntity {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    private Long requestedById;

    @Column(length = 1000)
    private String symptoms;

    /** JSON of the structured answer (red flag + considerations). */
    @Column(length = 20000)
    private String aiSuggestions;

    @Column(length = 120)
    private String recommendedSpecialization;

    @Column(length = 20)
    private String severity;

    @Column(length = 300)
    private String disclaimer = "Suggestions, not a diagnosis.";
}
