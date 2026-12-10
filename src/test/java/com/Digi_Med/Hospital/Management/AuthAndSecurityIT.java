package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Login, JWT, error format and role denials that apply everywhere. */
class AuthAndSecurityIT extends IntegrationTest {

    @Test
    void loginReturnsTokenAndIsAudited() throws Exception {
        Actor doc = doctor();
        var res = post(null, "/api/auth/login", Map.of("email", doc.user().getEmail(), "password", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.user.role").value("DOCTOR"));
        String token = body(res).get("accessToken").asText();
        assertThat(token).isNotBlank();
        assertThat(auditCount("LOGIN", "User", doc.id())).isEqualTo(1);
    }

    @Test
    void wrongPasswordAndUnknownUserGiveTheSame401() throws Exception {
        Actor doc = doctor();
        post(null, "/api/auth/login", Map.of("email", doc.user().getEmail(), "password", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
        post(null, "/api/auth/login", Map.of("email", "nobody@test.local", "password", "wrong"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("BAD_CREDENTIALS"));
    }

    @Test
    void validationErrorsUseCodeMessageField() throws Exception {
        post(null, "/api/auth/login", Map.of("email", "not-an-email", "password", ""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").exists())
                .andExpect(jsonPath("$.message").exists())
                .andExpect(jsonPath("$.field").exists());
    }

    @Test
    void apiNeedsAToken() throws Exception {
        get(null, "/api/auth/me").andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").exists());
        get(null, "/api/patients").andExpect(status().isUnauthorized());
    }

    @Test
    void disabledUserIsRejectedEvenWithAValidToken() throws Exception {
        Actor nurse = nurse();
        nurse.user().setEnabled(false);
        users.save(nurse.user());
        get(nurse, "/api/auth/me").andExpect(status().isUnauthorized());
    }

    @Test
    void adminAreaIsAdminOnly() throws Exception {
        get(doctor(), "/api/admin/users").andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        get(nurse(), "/api/admin/users").andExpect(status().isForbidden());
        get(admin(), "/api/admin/users").andExpect(status().isOk());
    }

    @Test
    void adminCreatesNurseButNotDoctorThroughStaffEndpoint() throws Exception {
        Actor admin = admin();
        post(admin, "/api/admin/users", Map.of("email", "new.nurse." + System.nanoTime() + "@test.local", "fullName", "New Nurse",
                "role", "NURSE", "password", "Strong-Pass-123")).andExpect(status().isCreated());
        post(admin, "/api/admin/users", Map.of("email", "new.doc." + System.nanoTime() + "@test.local", "fullName", "New Doc",
                "role", "DOCTOR", "password", "Strong-Pass-123")).andExpect(status().is4xxClientError());
    }

    @Test
    void referenceDataAndSwaggerAreReachable() throws Exception {
        get(nurse(), "/api/reference").andExpect(status().isOk()).andExpect(jsonPath("$.districts.length()").value(64));
        get(null, "/v3/api-docs").andExpect(status().isOk());
    }
}
