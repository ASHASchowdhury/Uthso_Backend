package com.Digi_Med.Hospital.Management.dtos;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** Admin creates a doctor: login account + doctor profile in one step. */
@Data
public class DoctorRegistrationRequest {

    @NotBlank(message = "First name is required")
    private String firstName;

    @NotBlank(message = "Last name is required")
    private String lastName;

    @NotBlank(message = "Specialty is required")
    private String specialization;

    private String unit;
    private String department;
    private String qualification;
    private String experience;

    @NotBlank(message = "License number is required")
    private String licenseNumber;

    @Pattern(regexp = "^(?:\\+?88)?01[3-9]\\d{8}$", message = "Enter a Bangladesh mobile number (01XXXXXXXXX)")
    private String phoneNumber;

    @Email(message = "Invalid email format")
    private String email;

    private String consultationFee;
    private String availability;
    private String chamberAddress;
    private String room;
    private boolean unitHead;

    @NotBlank(message = "Login email is required")
    @Email(message = "Invalid login email format")
    private String loginEmail;

    /** Required on create, ignored on update. */
    @Size(min = 10, message = "Password must be at least 10 characters")
    private String loginPassword;
}
