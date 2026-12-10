package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.LoginRequest;
import com.Digi_Med.Hospital.Management.dtos.LoginResponse;
import com.Digi_Med.Hospital.Management.dtos.UserDtos;
import com.Digi_Med.Hospital.Management.services.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
@Tag(name = "Auth")
public class AuthController {

    private final UserService userService;

    @PostMapping("/login")
    @Operation(summary = "Sign in and receive a JWT (401 with one generic message on failure)")
    public LoginResponse login(@Valid @RequestBody LoginRequest loginRequest) {
        return userService.login(loginRequest);
    }

    @GetMapping("/me")
    public UserDtos.UserSummary me() {
        return userService.me();
    }

    @PostMapping("/password")
    public ResponseEntity<Void> changePassword(@Valid @RequestBody UserDtos.ChangePasswordRequest request) {
        userService.changePassword(request);
        return ResponseEntity.noContent().build();
    }
}
