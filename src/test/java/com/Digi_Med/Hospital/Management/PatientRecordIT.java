package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.models.LabResult;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screen 3: patient record, results, notes, vitals, orders. */
class PatientRecordIT extends IntegrationTest {

    @Test
    void doctorSeesFullSummaryWithCriticalResultFirstAndTheViewIsAudited() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, true, Sex.MALE);
        lab(p, "Sodium", "4.0", false, clock.instant().minus(Duration.ofHours(2)));
        LabResult k = lab(p, "Potassium", "6.6", true, clock.instant().minus(Duration.ofMinutes(10)));
        biopsy(p, "Metastatic adenocarcinoma.");
        JsonNode s = body(get(doc, "/api/patients/{id}/summary", p.getId()).andExpect(status().isOk()));
        assertThat(s.get("clinicalAccess").asBoolean()).isTrue();
        assertThat(s.get("keyResults").get(0).get("id").asLong()).isEqualTo(k.getId());
        assertThat(s.get("keyResults").get(0).get("critical").asBoolean()).isTrue();
        assertThat(s.get("cupReadiness").get("canRun").asBoolean()).isTrue();
        assertThat(s.get("cupReadiness").get("stage").asInt()).isEqualTo(1);
        assertThat(s.get("pathway").get(0).get("state").asText()).isEqualTo("DONE");
        assertThat(auditCount("VIEW", "PatientRecord", p.getId())).isGreaterThanOrEqualTo(1);
    }

    @Test
    void frontDeskGetsIdentityOnlyAndIsDeniedClinicalTabs() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        Actor admin = admin();
        JsonNode s = body(get(admin, "/api/patients/{id}/summary", p.getId()).andExpect(status().isOk()));
        assertThat(s.get("clinicalAccess").asBoolean()).isFalse();
        assertThat(s.path("diagnosis").isMissingNode() || s.path("diagnosis").isNull()).isTrue();
        assertThat(s.get("safety").get("phone").asText()).doesNotContain(p.getMobile());
        get(admin, "/api/patients/{id}/results", p.getId()).andExpect(status().isForbidden());
        get(admin, "/api/patients/{id}/notes", p.getId()).andExpect(status().isForbidden());
        get(admin, "/api/patients/{id}/history", p.getId()).andExpect(status().isForbidden());
    }

    @Test
    void nurseRecordsVitalsButCannotOrderTests() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        Actor nurse = nurse();
        var res = post(nurse, "/api/patients/{id}/vitals", Map.of("systolic", 128, "diastolic", 82, "pulse", 88, "spo2", 97), p.getId())
                .andExpect(status().isCreated());
        assertThat(auditCount("CREATE", "VitalSign", body(res).get("id").asLong())).isEqualTo(1);
        post(nurse, "/api/patients/{id}/vitals", Map.of(), p.getId()).andExpect(status().isUnprocessableEntity());
        Map<String, Object> order = Map.of("test", "CT chest", "urgency", "URGENT", "reason", "Breathless");
        post(nurse, "/api/patients/{id}/orders", order, p.getId()).andExpect(status().isForbidden());
        post(doc, "/api/patients/{id}/orders", order, p.getId()).andExpect(status().isCreated());
    }

    @Test
    void draftNotesArePrivateUntilSignedAndSignedNotesAreImmutable() throws Exception {
        Actor doc = doctor();
        Actor other = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        Map<String, Object> draft = new HashMap<>(Map.of("title", "Clinic note", "text", "Seen today.", "sign", false));
        Long noteId = body(post(doc, "/api/patients/{id}/notes", draft, p.getId()).andExpect(status().isCreated())).get("id").asLong();
        assertThat(body(get(other, "/api/patients/{id}/notes", p.getId())).size()).isZero();
        put(other, "/api/notes/{id}", Map.of("title", "x", "text", "y"), noteId).andExpect(status().isForbidden());
        put(doc, "/api/notes/{id}", Map.of("title", "Clinic note", "text", "Seen today. Stable."), noteId).andExpect(status().isOk());
        post(doc, "/api/notes/{id}/sign", null, noteId).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SIGNED"));
        put(doc, "/api/notes/{id}", Map.of("title", "x", "text", "y"), noteId).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NOTE_SIGNED"));
        assertThat(body(get(other, "/api/patients/{id}/notes", p.getId())).size()).isEqualTo(1);
    }

    @Test
    void askUtshoDraftIsUnsignedAndLabelled() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        post(doc, "/api/patients/{id}/notes/draft", Map.of("text", "Summary of results.", "origin", "ask-utsho"), p.getId())
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.title").value("Drafted with Ask Utsho"));
        post(nurse(), "/api/patients/{id}/notes/draft", Map.of("text", "x", "origin", "ask-utsho"), p.getId()).andExpect(status().isForbidden());
    }

    @Test
    void criticalLabIngestNotifiesLeadDoctorAndAcknowledgeCanBeUndoneWithin10s() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        Map<String, Object> lab = new HashMap<>(Map.of("testName", "Potassium", "valueText", "6.8", "valueNumeric", 6.8,
                "unit", "mmol/L", "rangeLow", 3.5, "rangeHigh", 5.1, "critical", true));
        post(nurse(), "/api/patients/{id}/labs", lab, p.getId()).andExpect(status().isForbidden());
        Long labId = body(post(admin(), "/api/patients/{id}/labs", lab, p.getId()).andExpect(status().isCreated())).get("id").asLong();

        JsonNode notes = body(get(doc, "/api/me/notifications"));
        assertThat(notes.get(0).get("type").asText()).isEqualTo("CRITICAL_RESULT");

        post(doc, "/api/results/lab/{id}/sign", null, labId).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("ACKNOWLEDGE_FIRST"));
        post(nurse(), "/api/results/{id}/acknowledge", null, labId).andExpect(status().isForbidden());
        post(doc, "/api/results/{id}/acknowledge", null, labId).andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedBy").value(doc.user().getFullName()));
        post(doctor(), "/api/results/{id}/acknowledge/undo", null, labId).andExpect(status().isForbidden());
        post(doc, "/api/results/{id}/acknowledge/undo", null, labId).andExpect(status().isOk())
                .andExpect(jsonPath("$.acknowledgedAt").doesNotExist());
        assertThat(auditCount("ACKNOWLEDGE", "LabResult", labId)).isEqualTo(1);
        assertThat(auditCount("UNDO_ACKNOWLEDGE", "LabResult", labId)).isEqualTo(1);
    }

    @Test
    void labTrendReturnsSeriesOldestFirst() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Creatinine", "1.0", false, clock.instant().minus(Duration.ofDays(20)));
        lab(p, "Creatinine", "1.4", false, clock.instant().minus(Duration.ofDays(2)));
        get(doc, "/api/patients/{id}/results/trend?test=creatinine", p.getId()).andExpect(status().isOk())
                .andExpect(jsonPath("$.points.length()").value(2))
                .andExpect(jsonPath("$.points[1].value").value("1.4"));
    }
}
