package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.DoctorRegistrationRequest;
import com.Digi_Med.Hospital.Management.dtos.DoctorResponseDTO;

import java.util.List;

public interface DoctorService {
    DoctorResponseDTO registerDoctor(DoctorRegistrationRequest request);

    DoctorResponseDTO getDoctorById(Long id);

    DoctorResponseDTO getDoctorByLicenseNumber(String licenseNumber);

    /** Active consultants for the lead-consultant and booking pickers. */
    List<DoctorResponseDTO> getActiveDoctors();

    DoctorResponseDTO updateDoctor(Long id, DoctorRegistrationRequest request);

    /** No hard deletes of clinicians: deactivating also disables the login. */
    void activateDoctor(Long id);

    void deactivateDoctor(Long id);
}
