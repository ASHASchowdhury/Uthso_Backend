package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screens 1 (Today) and 7 (Tumour board). */
class BoardAndTodayIT extends IntegrationTest {

    @Test
    void todayPutsCriticalResultsFirstAndIsDoctorOnly() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Potassium", "6.7", true, clock.instant().minus(Duration.ofMinutes(30)));
        JsonNode today = body(get(doc, "/api/me/today").andExpect(status().isOk()));
        assertThat(today.get("urgent").get(0).get("kind").asText()).isEqualTo("CRITICAL_LAB");
        assertThat(today.get("urgent").get(0).get("minutesWaiting").asLong()).isGreaterThanOrEqualTo(29);
        get(nurse(), "/api/me/today").andExpect(status().isForbidden());
        get(admin(), "/api/me/today").andExpect(status().isForbidden());
    }

    @Test
    void chairRecordsOutcomeWhichCreatesTasksAndASignedNote() throws Exception {
        Actor chair = doctor();
        Actor lead = doctor();
        Actor admin = admin();
        Patient p = patient(lead, false, Sex.FEMALE);
        Instant start = clock.instant().plus(Duration.ofDays(1));
        Map<String, Object> request = Map.of("startsAt", start.toString(),
                "endsAt", start.plus(Duration.ofHours(1)).toString(), "room", "Board room", "chairUserId", chair.id(),
                "attendees", List.of(Map.of("userId", lead.id(), "specialty", "Medical Oncology")));
        post(doctor(), "/api/board/meetings", request).andExpect(status().isForbidden());
        JsonNode meeting = body(post(admin, "/api/board/meetings", request).andExpect(status().isCreated()));
        long meetingId = meeting.get("id").asLong();

        JsonNode bc = body(post(lead, "/api/board/meetings/{id}/cases", Map.of("patientId", p.getId(), "question", "Adjuvant plan?"), meetingId)
                .andExpect(status().isCreated()));
        long caseId = bc.get("id").asLong();
        Map<String, Object> outcome = Map.of("plan", "START_TREATMENT", "summary", "Agreed adjuvant chemotherapy.",
                "actions", List.of(Map.of("task", "Book chemo day-care", "ownerUserId", lead.id())), "version", bc.get("version").asLong());

        post(lead, "/api/board/cases/{id}/outcome", outcome, caseId).andExpect(status().isForbidden());
        post(nurse(), "/api/board/cases/{id}/outcome", outcome, caseId).andExpect(status().isForbidden());
        JsonNode res = body(post(chair, "/api/board/cases/{id}/outcome", outcome, caseId).andExpect(status().isOk()));
        assertThat(res.get("taskIds").size()).isEqualTo(1);
        assertThat(res.get("noteId").asLong()).isPositive();

        assertThat(body(get(lead, "/api/me/tasks")).toString()).contains("Book chemo day-care");
        assertThat(body(get(lead, "/api/patients/{id}/notes", p.getId())).toString()).contains("BOARD_OUTCOME");
        post(chair, "/api/board/cases/{id}/outcome", outcome, caseId).andExpect(status().isConflict());
        get(nurse(), "/api/board/meetings/{id}", meetingId).andExpect(status().isOk())
                .andExpect(jsonPath("$.cases[0].status").value("DECIDED"));
        get(admin, "/api/board/meetings/{id}", meetingId).andExpect(status().isForbidden());
    }
}
