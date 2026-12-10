package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** A session in a doctor's week. Only CLINIC blocks contain bookable slots. */
@Entity
@Table(name = "schedule_blocks")
@Getter
@Setter
@NoArgsConstructor
public class ScheduleBlock extends BaseEntity {

    public enum Type {
        CLINIC("Clinic"), WARD("Ward round"), CHEMO("Day-care chemo"), BOARD("Tumour board"), ADMIN("Admin/teaching");
        private final String label;
        Type(String label) { this.label = label; }
        public String label() { return label; }
    }

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;

    @Column(nullable = false)
    private Instant startAt;

    @Column(nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Type type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 200)
    private String location;

    /** Friday/Saturday sessions opened by an admin. */
    @Column(nullable = false)
    private boolean extraSession;
}
