package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "patient_documents")
@Getter
@Setter
@NoArgsConstructor
public class PatientDocument extends ClinicalRecord {

    public enum Type { REFERRAL, REPORT, OUTSIDE_RECORD, NGS_REPORT }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Type type;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, length = 255)
    private String fileName;

    @Column(nullable = false, length = 100)
    private String contentType;

    @Column(nullable = false)
    private long sizeBytes;

    /** Key inside the hospital's own document store; files never leave the server. */
    @Column(nullable = false, length = 300)
    private String storageKey;

    @Column(name = "sha256", nullable = false, length = 64)
    private String sha256;

    private LocalDate documentDate;

    @Column(nullable = false)
    private boolean uploadedAtRegistration;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "uploaded_by_id", nullable = false)
    private User uploadedBy;
}
