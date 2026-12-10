package com.Digi_Med.Hospital.Management.dtos;

import lombok.Data;

import java.time.Instant;

@Data
public class DoctorResponseDTO {
    private Long id;
    private Long userId;
    private String fullName;
    private String firstName;
    private String lastName;
    private String specialization;
    private String unit;
    private String department;
    private String qualification;
    private String experience;
    private String licenseNumber;
    private String phoneNumber;
    private String email;
    private String loginEmail;
    private String consultationFee;
    private String availability;
    private String chamberAddress;
    private String room;
    private boolean unitHead;
    private String status;
    private Instant createdAt;
}
