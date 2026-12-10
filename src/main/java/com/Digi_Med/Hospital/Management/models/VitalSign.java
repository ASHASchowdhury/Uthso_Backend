package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "vital_signs")
@Getter
@Setter
@NoArgsConstructor
public class VitalSign extends BaseEntity {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "recorded_by_id", nullable = false)
    private User recordedBy;

    @Column(nullable = false)
    private Instant recordedAt;

    private Integer systolic;
    private Integer diastolic;
    private Integer pulse;
    private Integer respiratoryRate;
    @Column(name = "temperature_c")
    private Double temperatureC;
    @Column(name = "spo2")
    private Integer spo2;
    private Double weightKg;
}
