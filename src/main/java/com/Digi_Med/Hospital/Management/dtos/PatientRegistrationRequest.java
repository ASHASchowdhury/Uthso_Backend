package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.util.BdReference;
import jakarta.validation.constraints.*;

import java.time.LocalDate;

/** Register patient (screen 7). The MRN is never sent: the server generates it. */
public record PatientRegistrationRequest(
        @NotBlank(message = "Full name is required") @Size(max = 160) String fullName,
        @Size(max = 160) @Pattern(regexp = "^[\\u0980-\\u09FF\\s.\\-]*$", message = "Use Bangla script for the Bangla name") String nameBn,
        @NotNull(message = "Date of birth is required") @Past(message = "Date of birth must be in the past") LocalDate dateOfBirth,
        @NotNull(message = "Sex is required") Sex sex,
        @Pattern(regexp = "^(\\d{10}|\\d{13}|\\d{17})$", message = "National ID or birth registration no. must be 10, 13 or 17 digits") String nid,
        @Pattern(regexp = "^(Unknown|A\\+|B\\+|O\\+|AB\\+|A-|B-|O-|AB-)$", message = "Unknown blood group") String bloodGroup,
        @NotBlank(message = "Mobile is required") @Pattern(regexp = BdReference.MOBILE_REGEX, message = "Enter a Bangladesh mobile number (01XXXXXXXXX)") String mobile,
        @NotBlank(message = "District is required") String district,
        @Size(max = 500) String address,
        @NotBlank(message = "Emergency contact is required") @Size(max = 160) String emergencyContactName,
        @NotBlank(message = "Emergency phone is required") @Pattern(regexp = BdReference.MOBILE_REGEX, message = "Enter a Bangladesh mobile number (01XXXXXXXXX)") String emergencyContactPhone,
        @NotNull(message = "Language for messages is required") Patient.MessageLanguage messageLanguage,
        @NotNull(message = "Referral reason is required") Patient.ReferralReason referralReason,
        @Size(max = 200) String referredBy,
        @NotNull(message = "Lead consultant is required") Long leadDoctorId,
        @AssertTrue(message = "Consent to treatment and medical record is required") boolean consentCare,
        boolean consentResearch,
        boolean consentSms) {
}
