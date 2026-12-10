package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "doctors")
@Getter
@Setter
@NoArgsConstructor
public class Doctor extends BaseEntity {

    public static final String ACTIVE = "ACTIVE";
    public static final String INACTIVE = "INACTIVE";

    @OneToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Column(nullable = false, length = 80)
    private String firstName;

    @Column(nullable = false, length = 80)
    private String lastName;

    /** Specialty, e.g. "Medical oncology". */
    @Column(nullable = false, length = 120)
    private String specialization;

    @Column(length = 120)
    private String unit;

    @Column(length = 120)
    private String department;

    @Column(length = 200)
    private String qualification;

    @Column(length = 60)
    private String experience;

    @Column(unique = true, length = 60)
    private String licenseNumber;

    @Column(length = 20)
    private String phoneNumber;

    /** Contact email shown to colleagues; the login email lives on User. */
    @Column(length = 160)
    private String email;

    @Column(length = 30)
    private String consultationFee;

    @Column(length = 200)
    private String availability;

    @Column(length = 300)
    private String chamberAddress;

    @Column(length = 80)
    private String room;

    /** Receives escalations for unacknowledged critical results in this unit. */
    @Column(nullable = false)
    private boolean unitHead;

    @Column(nullable = false, length = 20)
    private String status = ACTIVE;

    public String getFullName() {
        return "Dr. " + firstName + " " + lastName;
    }

    public String getShortName() {
        return "Dr. " + (firstName.isEmpty() ? "" : firstName.charAt(0) + ". ") + lastName;
    }

    public boolean isActive() {
        return ACTIVE.equals(status);
    }
}
