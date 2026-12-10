package com.Digi_Med.Hospital.Management.models;

import com.Digi_Med.Hospital.Management.util.NidAttributeConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.time.Period;

@Entity
@Table(name = "patients")
@Getter
@Setter
@NoArgsConstructor
public class Patient extends BaseEntity {

    public enum CarePhase { WORKUP, CUP_WORKUP, TREATMENT, FOLLOW_UP, DISCHARGED }

    public enum ReferralReason {
        CUP_WORKUP("Cancer of unknown primary work-up"),
        SUSPECTED_CANCER("Suspected cancer"),
        CONFIRMED_CANCER_TREATMENT("Confirmed cancer, treatment"),
        SECOND_OPINION("Second opinion");

        private final String label;
        ReferralReason(String label) { this.label = label; }
        public String label() { return label; }
    }

    public enum MessageLanguage { BN, EN }

    /** Server generated, PAT-NNNN. */
    @Column(nullable = false, unique = true, length = 20)
    private String mrn;

    @Column(nullable = false, length = 160)
    private String fullName;

    @Column(length = 160)
    private String nameBn;

    @Column(nullable = false)
    private LocalDate dateOfBirth;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private Sex sex;

    /** National ID / birth registration number, AES-GCM encrypted at rest. */
    @Convert(converter = NidAttributeConverter.class)
    @Column(name = "nid_encrypted", length = 512)
    private String nid;

    /** HMAC of the NID so duplicates can be found without decrypting. */
    @Column(length = 64)
    private String nidHash;

    @Column(nullable = false, length = 10)
    private String bloodGroup = "Unknown";

    @Column(nullable = false, length = 20)
    private String mobile;

    @Column(nullable = false, length = 60)
    private String district;

    @Column(length = 500)
    private String address;

    @Column(nullable = false, length = 160)
    private String emergencyContactName;

    @Column(nullable = false, length = 20)
    private String emergencyContactPhone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 5)
    private MessageLanguage messageLanguage = MessageLanguage.BN;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "lead_doctor_id", nullable = false)
    private Doctor leadDoctor;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 40)
    private ReferralReason referralReason;

    @Column(length = 200)
    private String referredBy;

    @Column(nullable = false)
    private boolean consentCare;

    /** Off by default; controls entry into any AI training / research export. */
    @Column(nullable = false)
    private boolean consentResearch;

    @Column(nullable = false)
    private boolean consentSms;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private CarePhase carePhase = CarePhase.WORKUP;

    @Column(length = 300)
    private String diagnosis;

    @Column(length = 500)
    private String diagnosisDetail;

    @Column(nullable = false)
    private boolean cup;

    /** TNM group (IIIC, IVA); blank for CUP. */
    @Column(length = 20)
    private String stage;

    @Column(length = 200)
    private String currentStep;

    private Integer ecog;

    /** Null = not recorded. "None known" must be an explicit entry. */
    @Column(length = 500)
    private String allergies;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private CancerSite confirmedPrimarySite;

    @Column(length = 30)
    private String confirmedPrimaryMethod;

    private Instant confirmedPrimaryAt;

    @Column(nullable = false, length = 20)
    private String status = "ACTIVE";

    private Long registeredById;

    public int ageOn(LocalDate today) {
        return Period.between(dateOfBirth, today).getYears();
    }

    public String getInitials() {
        String[] parts = fullName.trim().split("\\s+");
        String first = parts[0].substring(0, 1);
        String last = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (first + last).toUpperCase();
    }
}
