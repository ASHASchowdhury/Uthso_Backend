package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A released origin-model version. The card's numbers come from its results.json, never typed by hand. */
@Entity
@Table(name = "ai_model_versions")
@Getter
@Setter
@NoArgsConstructor
public class AiModelVersion extends BaseEntity {

    public enum Status { RESEARCH_PROTOTYPE, CLINICAL_VALIDATION, VALIDATED, RETIRED }

    @Column(nullable = false, unique = true, length = 40)
    private String version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Status status;

    @Column(nullable = false, length = 300)
    private String statusLine;

    @Column(length = 2000)
    private String purpose;

    /** The uploaded results.json, verbatim. */
    @Column(nullable = false, length = 200000)
    private String resultsJson;

    @Column(nullable = false)
    private boolean active;

    private Instant releasedAt;

    private Long uploadedById;
}
