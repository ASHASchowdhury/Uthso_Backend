package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.CancerSite;
import com.Digi_Med.Hospital.Management.models.Patient;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class PatientDtos {

    private PatientDtos() {
    }

    public record RegisterResponse(Long id, String mrn, Long leadDoctorId) { }

    public record DuplicateMatch(Long id, String mrn, String name, int age, String sex,
                                 List<String> matchedOn, int registeredYear, String message) { }

    public record SearchHit(Long id, String name, String mrn, int age, String sex) { }

    /**
     * A flag on the patients list. type: CUP_DECISION (teal), INCOMPLETE_WORKUP (gold),
     * MODELS_DISAGREE (gold), CRITICAL_LAB (brick). target tells the frontend where to open the patient.
     */
    public record Flag(String type, String label, String tone, String target) { }

    /** One row of the patients list. Clinical columns are null for roles without clinical access. */
    public record PatientRow(Long id, String name, String mrn, int age, String sex, String diagnosis, String stage,
                             String currentStep, Instant nextVisit, String phone, List<Flag> flags) { }

    public record NextMrn(String mrn, boolean preview) { }

    public record UpdateClinicalRequest(
            @Size(max = 300) String diagnosis,
            @Size(max = 500) String diagnosisDetail,
            Boolean cup,
            @Size(max = 20) String stage,
            Patient.CarePhase carePhase,
            @Size(max = 200) String currentStep,
            @Min(0) @Max(5) Integer ecog,
            @Size(max = 500) String allergies) { }

    public record ConfirmedPrimaryRequest(@NotNull CancerSite site,
                                          @NotBlank @Size(max = 30) String method,
                                          LocalDate confirmedOn) { }
}
