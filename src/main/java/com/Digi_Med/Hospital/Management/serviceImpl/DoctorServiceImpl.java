package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.DoctorRegistrationRequest;
import com.Digi_Med.Hospital.Management.dtos.DoctorResponseDTO;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Doctor;
import com.Digi_Med.Hospital.Management.models.Role;
import com.Digi_Med.Hospital.Management.models.User;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.UserRepository;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.DoctorService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class DoctorServiceImpl implements DoctorService {

    private final DoctorRepository doctorRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;

    @Override
    @Transactional
    public DoctorResponseDTO registerDoctor(DoctorRegistrationRequest request) {
        if (request.getLoginPassword() == null || request.getLoginPassword().isBlank()) {
            throw new BusinessRuleException("VALIDATION_FAILED", "Password is required", "loginPassword");
        }
        if (userRepository.existsByEmailIgnoreCase(request.getLoginEmail())) {
            throw new ConflictException("EMAIL_TAKEN", "Email already registered: " + request.getLoginEmail());
        }
        if (doctorRepository.findByLicenseNumber(request.getLicenseNumber()).isPresent()) {
            throw new ConflictException("LICENSE_TAKEN", "License number already registered: " + request.getLicenseNumber());
        }
        User user = new User();
        user.setEmail(request.getLoginEmail().trim().toLowerCase());
        user.setPassword(passwordEncoder.encode(request.getLoginPassword()));
        user.setFullName("Dr. " + request.getFirstName().trim() + " " + request.getLastName().trim());
        user.setPhoneNumber(request.getPhoneNumber());
        user.setRole(Role.DOCTOR);
        userRepository.save(user);

        Doctor doctor = new Doctor();
        doctor.setUser(user);
        apply(doctor, request);
        doctorRepository.save(doctor);
        audit.record("CREATE", "Doctor", doctor.getId(), null, "user=" + user.getId());
        return toDto(doctor);
    }

    @Override
    @Transactional(readOnly = true)
    public DoctorResponseDTO getDoctorById(Long id) {
        return toDto(load(id));
    }

    @Override
    @Transactional(readOnly = true)
    public DoctorResponseDTO getDoctorByLicenseNumber(String licenseNumber) {
        return toDto(doctorRepository.findByLicenseNumber(licenseNumber)
                .orElseThrow(() -> new NotFoundException("Doctor with license", licenseNumber)));
    }

    @Override
    @Transactional(readOnly = true)
    public List<DoctorResponseDTO> getActiveDoctors() {
        return doctorRepository.findActiveWithUser().stream().map(DoctorServiceImpl::toDto).toList();
    }

    @Override
    @Transactional
    public DoctorResponseDTO updateDoctor(Long id, DoctorRegistrationRequest request) {
        Doctor doctor = load(id);
        doctorRepository.findByLicenseNumber(request.getLicenseNumber())
                .filter(other -> !other.getId().equals(id))
                .ifPresent(other -> {
                    throw new ConflictException("LICENSE_TAKEN", "License number already registered: " + request.getLicenseNumber());
                });
        apply(doctor, request);
        User user = doctor.getUser();
        user.setFullName(doctor.getFullName());
        user.setPhoneNumber(request.getPhoneNumber());
        audit.record("UPDATE", "Doctor", id, null, null);
        return toDto(doctor);
    }

    @Override
    @Transactional
    public void activateDoctor(Long id) {
        Doctor doctor = load(id);
        doctor.setStatus(Doctor.ACTIVE);
        doctor.getUser().setEnabled(true);
        audit.record("ACTIVATE", "Doctor", id, null, null);
    }

    @Override
    @Transactional
    public void deactivateDoctor(Long id) {
        Doctor doctor = load(id);
        doctor.setStatus(Doctor.INACTIVE);
        doctor.getUser().setEnabled(false);
        audit.record("DEACTIVATE", "Doctor", id, null, null);
    }

    private Doctor load(Long id) {
        return doctorRepository.findById(id).orElseThrow(() -> new NotFoundException("Doctor", id));
    }

    private static void apply(Doctor d, DoctorRegistrationRequest r) {
        d.setFirstName(r.getFirstName().trim());
        d.setLastName(r.getLastName().trim());
        d.setSpecialization(r.getSpecialization());
        d.setUnit(r.getUnit());
        d.setDepartment(r.getDepartment());
        d.setQualification(r.getQualification());
        d.setExperience(r.getExperience());
        d.setLicenseNumber(r.getLicenseNumber());
        d.setPhoneNumber(r.getPhoneNumber());
        d.setEmail(r.getEmail());
        d.setConsultationFee(r.getConsultationFee());
        d.setAvailability(r.getAvailability());
        d.setChamberAddress(r.getChamberAddress());
        d.setRoom(r.getRoom());
        d.setUnitHead(r.isUnitHead());
    }

    static DoctorResponseDTO toDto(Doctor d) {
        DoctorResponseDTO dto = new DoctorResponseDTO();
        dto.setId(d.getId());
        dto.setUserId(d.getUser().getId());
        dto.setFullName(d.getFullName());
        dto.setFirstName(d.getFirstName());
        dto.setLastName(d.getLastName());
        dto.setSpecialization(d.getSpecialization());
        dto.setUnit(d.getUnit());
        dto.setDepartment(d.getDepartment());
        dto.setQualification(d.getQualification());
        dto.setExperience(d.getExperience());
        dto.setLicenseNumber(d.getLicenseNumber());
        dto.setPhoneNumber(d.getPhoneNumber());
        dto.setEmail(d.getEmail());
        dto.setLoginEmail(d.getUser().getEmail());
        dto.setConsultationFee(d.getConsultationFee());
        dto.setAvailability(d.getAvailability());
        dto.setChamberAddress(d.getChamberAddress());
        dto.setRoom(d.getRoom());
        dto.setUnitHead(d.isUnitHead());
        dto.setStatus(d.getStatus());
        dto.setCreatedAt(d.getCreatedAt());
        return dto;
    }
}
