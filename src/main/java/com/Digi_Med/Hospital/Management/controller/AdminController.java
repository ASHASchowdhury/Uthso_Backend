package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.DoctorRegistrationRequest;
import com.Digi_Med.Hospital.Management.dtos.DoctorResponseDTO;
import com.Digi_Med.Hospital.Management.dtos.UserDtos;
import com.Digi_Med.Hospital.Management.services.DoctorService;
import com.Digi_Med.Hospital.Management.services.UserService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Staff and doctor account administration. */
@RestController
@RequestMapping("/api/admin")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin")
public class AdminController {

    private final UserService userService;
    private final DoctorService doctorService;

    @GetMapping("/users")
    public List<UserDtos.UserSummary> listStaff() {
        return userService.listStaff();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    public UserDtos.UserSummary createStaff(@Valid @RequestBody UserDtos.CreateStaffRequest request) {
        return userService.createStaff(request);
    }

    @PostMapping("/users/{id}/enable")
    public UserDtos.UserSummary enable(@PathVariable Long id) {
        return userService.setEnabled(id, true);
    }

    @PostMapping("/users/{id}/disable")
    public UserDtos.UserSummary disable(@PathVariable Long id) {
        return userService.setEnabled(id, false);
    }

    @PostMapping("/doctors")
    @ResponseStatus(HttpStatus.CREATED)
    public DoctorResponseDTO registerDoctor(@Valid @RequestBody DoctorRegistrationRequest request) {
        return doctorService.registerDoctor(request);
    }

    @PutMapping("/doctors/{id}")
    public DoctorResponseDTO updateDoctor(@PathVariable Long id, @Valid @RequestBody DoctorRegistrationRequest request) {
        return doctorService.updateDoctor(id, request);
    }

    @PostMapping("/doctors/{id}/activate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void activate(@PathVariable Long id) {
        doctorService.activateDoctor(id);
    }

    @PostMapping("/doctors/{id}/deactivate")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deactivate(@PathVariable Long id) {
        doctorService.deactivateDoctor(id);
    }
}
