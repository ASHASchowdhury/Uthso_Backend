package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.Role;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class UserDtos {

    private UserDtos() {
    }

    public record UserSummary(Long id, String email, String fullName, Role role, Long doctorId,
                              boolean enabled, boolean phiAccess, Instant lastLoginAt) { }

    /** Create a nurse or admin account. Doctors are created through DoctorRegistrationRequest. */
    public record CreateStaffRequest(
            @NotBlank @Email String email,
            @NotBlank @Size(min = 10, message = "Password must be at least 10 characters") String password,
            @NotBlank String fullName,
            String phoneNumber,
            @NotNull Role role,
            boolean phiAccess) { }

    public record ChangePasswordRequest(@NotBlank String currentPassword,
                                        @NotBlank @Size(min = 10, message = "Password must be at least 10 characters") String newPassword) { }
}
