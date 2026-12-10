package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.LoginRequest;
import com.Digi_Med.Hospital.Management.dtos.LoginResponse;
import com.Digi_Med.Hospital.Management.dtos.UserDtos;
import com.Digi_Med.Hospital.Management.exception.ApiException;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Doctor;
import com.Digi_Med.Hospital.Management.models.Role;
import com.Digi_Med.Hospital.Management.models.User;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.UserRepository;
import com.Digi_Med.Hospital.Management.security.AppUserPrincipal;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.security.JwtService;
import com.Digi_Med.Hospital.Management.security.LoginThrottle;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.List;

@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

    /** Same answer for unknown email, wrong password or disabled account: no account enumeration. */
    private static final String BAD_LOGIN = "Invalid email or password.";

    private final UserRepository userRepository;
    private final DoctorRepository doctorRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;
    private final LoginThrottle loginThrottle;

    /** Hash checked for unknown emails so the response time does not reveal whether an account exists. */
    private volatile String dummyHash;

    @Override
    @Transactional(noRollbackFor = ApiException.class)
    public LoginResponse login(LoginRequest request) {
        loginThrottle.check(request.email());
        User user = userRepository.findByEmailIgnoreCase(request.email().trim()).orElse(null);
        boolean ok = passwordEncoder.matches(request.password(), user == null ? dummyHash() : user.getPassword());
        if (user == null || !ok || !user.isEnabled()) {
            audit.record("LOGIN_FAILED", "User", user == null ? null : user.getId(), null,
                    "email=" + request.email().trim().toLowerCase());
            loginThrottle.failed(request.email());
            throw new ApiException(HttpStatus.UNAUTHORIZED, "BAD_CREDENTIALS", BAD_LOGIN);
        }
        loginThrottle.succeeded(request.email());
        user.setLastLoginAt(clock.instant());
        Long doctorId = doctorRepository.findByUserId(user.getId()).map(Doctor::getId).orElse(null);
        AppUserPrincipal principal = new AppUserPrincipal(user.getId(), user.getEmail(), user.getFullName(), user.getRole(),
                doctorId, user.getPassword(), true);
        audit.record("LOGIN", "User", user.getId(), null, null);
        return new LoginResponse(jwtService.issue(principal), "Bearer", jwtService.ttlSeconds(), toSummary(user, doctorId));
    }

    @Override
    @Transactional(readOnly = true)
    public UserDtos.UserSummary me() {
        return toSummary(load(currentUser.id()), currentUser.get().doctorId());
    }

    @Override
    @Transactional
    public void changePassword(UserDtos.ChangePasswordRequest request) {
        User user = load(currentUser.id());
        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new BusinessRuleException("BAD_CREDENTIALS", "Current password is wrong.", "currentPassword");
        }
        user.setPassword(passwordEncoder.encode(request.newPassword()));
        audit.record("CHANGE_PASSWORD", "User", user.getId(), null, null);
    }

    @Override
    @Transactional
    public UserDtos.UserSummary createStaff(UserDtos.CreateStaffRequest request) {
        if (request.role() == Role.DOCTOR) {
            throw new BusinessRuleException("USE_DOCTOR_ENDPOINT", "Create doctors with POST /api/admin/doctors.", "role");
        }
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw new ConflictException("EMAIL_TAKEN", "Email already registered: " + request.email());
        }
        User user = new User();
        user.setEmail(request.email().trim().toLowerCase());
        user.setPassword(passwordEncoder.encode(request.password()));
        user.setFullName(request.fullName().trim());
        user.setPhoneNumber(request.phoneNumber());
        user.setRole(request.role());
        user.setPhiAccess(request.phiAccess());
        userRepository.save(user);
        audit.record("CREATE", "User", user.getId(), null, "role=" + user.getRole());
        return toSummary(user, null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserDtos.UserSummary> listStaff() {
        return userRepository.findAll().stream()
                .map(u -> toSummary(u, doctorRepository.findByUserId(u.getId()).map(Doctor::getId).orElse(null)))
                .toList();
    }

    @Override
    @Transactional
    public UserDtos.UserSummary setEnabled(Long userId, boolean enabled) {
        User user = load(userId);
        if (user.getId().equals(currentUser.id()) && !enabled) {
            throw new BusinessRuleException("SELF_DISABLE", "You cannot disable your own account.");
        }
        user.setEnabled(enabled);
        audit.record(enabled ? "ENABLE" : "DISABLE", "User", userId, null, null);
        return toSummary(user, doctorRepository.findByUserId(userId).map(Doctor::getId).orElse(null));
    }

    private String dummyHash() {
        if (dummyHash == null) {
            dummyHash = passwordEncoder.encode("not-a-real-password-" + System.nanoTime());
        }
        return dummyHash;
    }

    private User load(Long id) {
        return userRepository.findById(id).orElseThrow(() -> new NotFoundException("User", id));
    }

    static UserDtos.UserSummary toSummary(User u, Long doctorId) {
        return new UserDtos.UserSummary(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), doctorId,
                u.isEnabled(), u.isPhiAccess(), u.getLastLoginAt());
    }
}
