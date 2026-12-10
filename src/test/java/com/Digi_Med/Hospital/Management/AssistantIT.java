package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screen 4: Ask Utsho side panel. */
class AssistantIT extends IntegrationTest {

    @Test
    void answersCiteSourcesAndIdentifiersNeverReachTheModel() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Potassium", "6.6", true, clock.instant().minus(Duration.ofHours(1)));
        when(languageModelClient.complete(anyString(), anyString())).thenReturn("Potassium is 6.6 mmol/L, flagged critical [1].");

        JsonNode a = body(post(doc, "/api/patients/{id}/assistant/ask",
                Map.of("question", "What is " + p.getFullName() + " potassium? MRN " + p.getMrn()), p.getId()).andExpect(status().isOk()));
        assertThat(a.get("found").asBoolean()).isTrue();
        assertThat(a.get("citations").get(0).get("source").get("type").asText()).isEqualTo("LAB");

        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(languageModelClient).complete(anyString(), prompt.capture());
        assertThat(prompt.getValue()).doesNotContain(p.getFullName()).doesNotContain(p.getMrn()).contains("[PATIENT]");
        assertThat(jdbc.queryForObject("select count(*) from assistant_logs where patient_id = ?", Long.class, p.getId())).isEqualTo(1);
    }

    @Test
    void noMatchingRecordSaysNotFoundWithoutCallingTheModel() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        reset(languageModelClient);
        post(doc, "/api/patients/{id}/assistant/ask", Map.of("question", "zzqx"), p.getId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.text").value("Not found in the record."))
                .andExpect(jsonPath("$.found").value(false));
        verifyNoInteractions(languageModelClient);
    }

    @Test
    void uncitedModelAnswerIsNotShown() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Sodium", "4.0", false, clock.instant());
        when(languageModelClient.complete(anyString(), anyString())).thenReturn("Sodium is fine.");
        post(doc, "/api/patients/{id}/assistant/ask", Map.of("question", "sodium"), p.getId())
                .andExpect(jsonPath("$.found").value(false)).andExpect(jsonPath("$.text").value("Not found in the record."));
    }

    @Test
    void symptomCheckTriagesFeverOnChemoAsUrgent() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        post(nurse(), "/api/patients/{id}/assistant/symptom-check", Map.of("symptoms", "Fever 38.5 since morning, had chemo last week"), p.getId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.level").value("URGENT"))
                .andExpect(jsonPath("$.matchedRules[0]").value("NEUTROPENIC_SEPSIS"));
    }

    @Test
    void briefHasSourcesAndAssistantIsClinicalOnly() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Potassium", "6.6", true, clock.instant());
        JsonNode brief = body(get(doc, "/api/patients/{id}/assistant/brief", p.getId()).andExpect(status().isOk()));
        assertThat(brief.get("lines").get(0).get("urgent").asBoolean()).isTrue();
        assertThat(brief.get("lines").get(0).get("source")).isNotNull();
        get(admin(), "/api/patients/{id}/assistant/brief", p.getId()).andExpect(status().isForbidden());
        post(nurse(), "/api/patients/{id}/assistant/draft-note", null, p.getId()).andExpect(status().isForbidden());
        post(doc, "/api/patients/{id}/assistant/draft-note", null, p.getId()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.signed").value(false));
    }
}
