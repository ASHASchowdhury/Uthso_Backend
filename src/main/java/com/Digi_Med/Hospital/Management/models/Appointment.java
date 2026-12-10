package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "appointments")
@Getter
@Setter
@NoArgsConstructor
public class Appointment extends BaseEntity {

    public enum Status {
        BOOKED("Booked"), CHECKED_IN("Checked in"), SEEN("Seen"), DNA("Did not attend"), CANCELLED("Cancelled");
        private final String label;
        Status(String label) { this.label = label; }
        public String label() { return label; }
        public boolean active() { return this == BOOKED || this == CHECKED_IN || this == SEEN; }
    }

    public enum VisitType {
        NEW_CONSULTATION("New consultation", 30), FOLLOW_UP("Follow-up", 15),
        RESULTS_DISCUSSION("Results discussion", 20), CHEMO_REVIEW("Chemo review", 15);
        private final String label;
        private final int minutes;
        VisitType(String label, int minutes) { this.label = label; this.minutes = minutes; }
        public String label() { return label; }
        public int minutes() { return minutes; }
    }

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "doctor_id", nullable = false)
    private Doctor doctor;

    @Column(nullable = false)
    private Instant startAt;

    @Column(nullable = false)
    private Instant endAt;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private VisitType visitType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.BOOKED;

    /** Reason for visit, e.g. "Results: decide primary". Never sent by SMS. */
    @Column(length = 300)
    private String reason;

    @Column(length = 1000)
    private String notes;

    @Column(nullable = false, unique = true, length = 30)
    private String appointmentNumber;

    @Column(nullable = false)
    private boolean smsRequested;

    @Column(nullable = false)
    private boolean smsSent;

    private Instant reminderSentAt;

    private Instant checkedInAt;

    private Long bookedById;

    @Version
    @Column(nullable = false)
    private Long version;
}
