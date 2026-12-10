package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.PageResponse;
import com.Digi_Med.Hospital.Management.dtos.PatientDtos;
import com.Digi_Med.Hospital.Management.dtos.PatientRegistrationRequest;
import com.Digi_Med.Hospital.Management.dtos.PatientResponseDTO;

import java.time.LocalDate;
import java.util.List;

public interface PatientService {

    PatientDtos.RegisterResponse registerPatient(PatientRegistrationRequest request);

    /** Matches on name + DOB, mobile, or national ID (any of them). */
    List<PatientDtos.DuplicateMatch> findDuplicates(String name, LocalDate dob, String mobile, String nid);

    PatientDtos.NextMrn nextMrnPreview();

    /** Quick search (2+ characters): name contains, MRN exact (ranked first), mobile contains. */
    List<PatientDtos.SearchHit> search(String q);

    /** Patients screen: tab = mine|treatment|cup|followup|all, sort = next_visit|name|stage. */
    PageResponse<PatientDtos.PatientRow> list(String tab, String q, String sort, int page, Integer size);

    PatientResponseDTO getIdentity(Long id);

    PatientResponseDTO updateDemographics(Long id, PatientRegistrationRequest request);

    void updateClinical(Long id, PatientDtos.UpdateClinicalRequest request);

    void recordConfirmedPrimary(Long id, PatientDtos.ConfirmedPrimaryRequest request);
}
