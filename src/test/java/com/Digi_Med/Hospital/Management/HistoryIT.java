package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.models.LabResult;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screen 8: history timeline and background. */
class HistoryIT extends IntegrationTest {

    @Test
    void timelineGroupsLabsAndFiltersByType() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, true, Sex.MALE);
        Instant at = clock.instant().minus(Duration.ofDays(3));
        lab(p, "Sodium", "4.0", false, at);
        biopsy(p, "Adenocarcinoma.");
        JsonNode all = body(get(nurse(), "/api/patients/{id}/history", p.getId()).andExpect(status().isOk()));
        assertThat(all.get("total").asInt()).isEqualTo(2);
        JsonNode onlyPath = body(get(doc, "/api/patients/{id}/history?type=PATHOLOGY", p.getId()));
        assertThat(onlyPath.get("total").asInt()).isEqualTo(1);
        assertThat(onlyPath.get("groups").get(0).get("entries").get(0).get("detail").asText()).contains("CK7+");
    }

    @Test
    void enteredInErrorKeepsTheEntryStruckThroughAndOnlyDoctorsCanDoIt() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        LabResult l = lab(p, "Glucose", "4.4", false, clock.instant().minus(Duration.ofDays(1)));
        Map<String, String> reason = Map.of("reason", "Wrong patient sample");
        post(nurse(), "/api/patients/{id}/history/LAB/{e}/entered-in-error", reason, p.getId(), l.getId()).andExpect(status().isForbidden());
        post(doc, "/api/patients/{id}/history/LAB/{e}/entered-in-error", Map.of("reason", ""), p.getId(), l.getId())
                .andExpect(status().isBadRequest());
        post(doc, "/api/patients/{id}/history/LAB/{e}/entered-in-error", reason, p.getId(), l.getId()).andExpect(status().isNoContent());
        JsonNode entry = body(get(doc, "/api/patients/{id}/history?type=LAB", p.getId())).get("groups").get(0).get("entries").get(0);
        assertThat(entry.get("enteredInError").asBoolean()).isTrue();
        assertThat(entry.get("errorReason").asText()).isEqualTo("Wrong patient sample");
        post(doc, "/api/patients/{id}/history/LAB/{e}/entered-in-error", reason, p.getId(), l.getId()).andExpect(status().isConflict());
        assertThat(auditCount("ENTERED_IN_ERROR", "LabResult", l.getId())).isEqualTo(1);
    }

    @Test
    void familyHistoryMentioningCancerIsHighlighted() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        put(doc, "/api/patients/{id}/background/FAMILY", Map.of("text", "Mother: breast cancer at 48."), p.getId())
                .andExpect(status().isOk()).andExpect(jsonPath("$.highlighted").value(true));
        put(doc, "/api/patients/{id}/background/SOCIAL", Map.of("text", "Non-smoker."), p.getId())
                .andExpect(jsonPath("$.highlighted").value(false));
        get(doc, "/api/patients/{id}/background", p.getId()).andExpect(jsonPath("$.length()").value(5));
        put(admin(), "/api/patients/{id}/background/FAMILY", Map.of("text", "x"), p.getId()).andExpect(status().isForbidden());
    }
}
