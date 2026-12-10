package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "medications")
@Getter
@Setter
@NoArgsConstructor
public class Medication extends BaseEntity {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "problem_id")
    private Problem problem;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(length = 100)
    private String dose;

    @Column(length = 100)
    private String frequency;

    @Column(length = 50)
    private String route;

    @Column(nullable = false)
    private boolean active = true;

    private LocalDate startDate;

    private Long prescribedById;
}
