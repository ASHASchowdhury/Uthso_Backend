package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Login throttling, password change, staff and doctor administration. */
class AccountsAndAdminIT extends IntegrationTest {

    @Test
    void fiveFailedLoginsLockTheEmailEvenForTheRightPassword() throws Exception {
        Actor nurse = nurse();
        String email = nurse.user().getEmail();
        for (int i = 0; i < 5; i++) {
            post(null, "/api/auth/login", Map.of("email", email, "password", "wrong-" + i)).andExpect(status().isUnauthorized());
        }
        post(null, "/api/auth/login", Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("TOO_MANY_ATTEMPTS"));
        // an unknown email is locked the same way, so the lock does not reveal which accounts exist
        String ghost = "ghost-" + UUID.randomUUID() + "@test.local";
        for (int i = 0; i < 5; i++) {
            post(null, "/api/auth/login", Map.of("email", ghost, "password", "x"));
        }
        post(null, "/api/auth/login", Map.of("email", ghost, "password", "x")).andExpect(status().isTooManyRequests());
        // other accounts are unaffected
        Actor doc = doctor();
        post(null, "/api/auth/login", Map.of("email", doc.user().getEmail(), "password", PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void successfulLoginResetsTheFailureCount() throws Exception {
        Actor doc = doctor();
        String email = doc.user().getEmail();
        for (int i = 0; i < 4; i++) {
            post(null, "/api/auth/login", Map.of("email", email, "password", "bad"));
        }
        post(null, "/api/auth/login", Map.of("email", email, "password", PASSWORD)).andExpect(status().isOk());
        for (int i = 0; i < 4; i++) {
            post(null, "/api/auth/login", Map.of("email", email, "password", "bad")).andExpect(status().isUnauthorized());
        }
        post(null, "/api/auth/login", Map.of("email", email, "password", PASSWORD)).andExpect(status().isOk());
    }

    @Test
    void passwordChangeNeedsTheCurrentPassword() throws Exception {
        Actor nurse = nurse();
        post(nurse, "/api/auth/password", Map.of("currentPassword", "wrong", "newPassword", "Another-Pass-123"))
                .andExpect(status().is4xxClientError());
        post(nurse, "/api/auth/password", Map.of("currentPassword", PASSWORD, "newPassword", "short"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").value("newPassword"));
        post(nurse, "/api/auth/password", Map.of("currentPassword", PASSWORD, "newPassword", "Another-Pass-123"))
                .andExpect(status().isNoContent());
        post(null, "/api/auth/login", Map.of("email", nurse.user().getEmail(), "password", "Another-Pass-123")).andExpect(status().isOk());
        post(null, "/api/auth/login", Map.of("email", nurse.user().getEmail(), "password", PASSWORD)).andExpect(status().isUnauthorized());
    }

    @Test
    void disablingAUserCutsOffTheirExistingToken() throws Exception {
        Actor admin = admin();
        Actor nurse = nurse();
        get(nurse, "/api/auth/me").andExpect(status().isOk());
        post(admin, "/api/admin/users/{id}/disable", null, nurse.id()).andExpect(status().isOk());
        get(nurse, "/api/auth/me").andExpect(status().isUnauthorized());
        post(admin, "/api/admin/users/{id}/enable", null, nurse.id()).andExpect(status().isOk());
        get(nurse, "/api/auth/me").andExpect(status().isOk());
        post(nurse(), "/api/admin/users/{id}/disable", null, nurse.id()).andExpect(status().isForbidden());
    }

    @Test
    void adminRegistersUpdatesAndDeactivatesADoctor() throws Exception {
        Actor admin = admin();
        String suffix = UUID.randomUUID().toString().substring(0, 6);
        Map<String, Object> req = new HashMap<>();
        req.put("firstName", "Nasima");
        req.put("lastName", "Akter");
        req.put("specialization", "Medical Oncology");
        req.put("unit", "Medical Oncology");
        req.put("licenseNumber", "BMDC-N-" + suffix);
        req.put("loginEmail", "nasima." + suffix + "@test.local");
        req.put("loginPassword", "Doctor-Pass-123");
        post(doctor(), "/api/admin/doctors", req).andExpect(status().isForbidden());
        JsonNode created = body(post(admin, "/api/admin/doctors", req).andExpect(status().isCreated()));
        long id = created.get("id").asLong();

        post(null, "/api/auth/login", Map.of("email", req.get("loginEmail"), "password", "Doctor-Pass-123"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.user.role").value("DOCTOR"))
                .andExpect(jsonPath("$.user.doctorId").value(id));

        req.put("room", "Room 501");
        put(admin, "/api/admin/doctors/{id}", req, id).andExpect(status().isOk());
        get(nurse(), "/api/doctors/{id}", id).andExpect(status().isOk());
        post(admin, "/api/admin/doctors", req).andExpect(status().isConflict()); // duplicate licence

        post(admin, "/api/admin/doctors/{id}/deactivate", null, id).andExpect(status().isNoContent());
        post(null, "/api/auth/login", Map.of("email", req.get("loginEmail"), "password", "Doctor-Pass-123"))
                .andExpect(status().isUnauthorized());
        assertThat(body(get(admin, "/api/doctors")).toString()).doesNotContain("BMDC-N-" + suffix);
        post(admin, "/api/admin/doctors/{id}/activate", null, id).andExpect(status().isNoContent());
    }
}
