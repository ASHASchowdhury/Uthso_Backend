package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "background_entries", uniqueConstraints = @UniqueConstraint(columnNames = {"patient_id", "section"}))
@Getter
@Setter
@NoArgsConstructor
public class BackgroundEntry extends BaseEntity {

    public enum Section {
        PAST_MEDICAL("Past medical"), SURGICAL("Surgical"), FAMILY("Family"), SOCIAL("Social"), SCREENING("Screening");
        private final String label;
        Section(String label) { this.label = label; }
        public String label() { return label; }
    }

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Section section;

    @Column(nullable = false, length = 5000)
    private String text;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by_id")
    private User updatedBy;
}
