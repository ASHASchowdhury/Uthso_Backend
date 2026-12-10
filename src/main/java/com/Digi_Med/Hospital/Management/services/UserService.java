package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.LoginRequest;
import com.Digi_Med.Hospital.Management.dtos.LoginResponse;
import com.Digi_Med.Hospital.Management.dtos.UserDtos;

import java.util.List;

public interface UserService {
    LoginResponse login(LoginRequest loginRequest);

    UserDtos.UserSummary me();

    void changePassword(UserDtos.ChangePasswordRequest request);

    UserDtos.UserSummary createStaff(UserDtos.CreateStaffRequest request);

    List<UserDtos.UserSummary> listStaff();

    UserDtos.UserSummary setEnabled(Long userId, boolean enabled);
}
