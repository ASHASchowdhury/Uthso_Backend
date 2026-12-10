package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.Instant;

/** A result or report that a doctor reviews and signs off. */
@MappedSuperclass
@Getter
@Setter
public abstract class ResultRecord extends ClinicalRecord {

    @Column(nullable = false)
    private Instant reportedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by_id")
    private User reviewedBy;

    private Instant reviewedAt;

    public boolean isReviewed() {
        return reviewedAt != null;
    }
}
