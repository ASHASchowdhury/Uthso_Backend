package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "notes")
@Getter
@Setter
@NoArgsConstructor
public class Note extends ClinicalRecord {

    public enum Type { CLINIC_NOTE, PROGRESS_NOTE, NURSING_NOTE, BOARD_OUTCOME, CUP_DECISION, PATIENT_EXPLANATION }

    public enum Status { DRAFT, SIGNED, ENTERED_IN_ERROR }

    public enum Origin { MANUAL, ASK_UTSHO, TUMOUR_BOARD, SYSTEM }

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id", nullable = false)
    private User author;

    @Column(length = 120)
    private String authorSpecialty;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Type type = Type.CLINIC_NOTE;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 20000)
    private String text;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.DRAFT;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Origin origin = Origin.MANUAL;

    private Instant signedAt;

    private Long appointmentId;
}
