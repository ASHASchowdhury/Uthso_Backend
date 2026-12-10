package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "lab_results")
@Getter
@Setter
@NoArgsConstructor
public class LabResult extends ResultRecord {

    /** H = above range, L = below range. Critical is a separate marker on top of H/L. */
    public enum Flag { NORMAL, H, L }

    @Column(nullable = false, length = 120)
    private String testName;

    @Column(length = 120)
    private String panel;

    @Column(nullable = false, length = 60)
    private String valueText;

    private Double valueNumeric;

    @Column(length = 30)
    private String unit;

    @Column(length = 60)
    private String rangeText;

    private Double rangeLow;

    private Double rangeHigh;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Flag flag = Flag.NORMAL;

    @Column(nullable = false)
    private boolean critical;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "acknowledged_by_id")
    private User acknowledgedBy;

    private Instant acknowledgedAt;

    /** Set when the unit head was notified (unacknowledged > 60 min). */
    private Instant escalatedAt;

    public boolean isUnacknowledgedCritical() {
        return critical && acknowledgedAt == null && !isEnteredInError();
    }
}
