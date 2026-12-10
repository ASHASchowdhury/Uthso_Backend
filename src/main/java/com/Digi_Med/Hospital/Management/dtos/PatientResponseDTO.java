package com.Digi_Med.Hospital.Management.dtos;

import java.time.Instant;
import java.time.LocalDate;

/** Identity and contact (what front desk may see). NID is always masked; phones masked for non-clinical roles. */
public record PatientResponseDTO(
        Long id, String mrn, String fullName, String nameBn, LocalDate dateOfBirth, int age, String sex,
        String nidMasked, String bloodGroup, String mobile, String district, String address,
        String emergencyContactName, String emergencyContactPhone, String messageLanguage,
        String referralReason, String referredBy, Long leadDoctorId, String leadDoctorName,
        boolean consentCare, boolean consentResearch, boolean consentSms, String status, Instant registeredAt) {
}
