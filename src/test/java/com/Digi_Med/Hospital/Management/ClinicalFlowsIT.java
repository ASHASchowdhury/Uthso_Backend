package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.client.InferenceClient;
import com.Digi_Med.Hospital.Management.exception.AssistantUnavailableException;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The remaining endpoints of each screen, end to end. */
class ClinicalFlowsIT extends IntegrationTest {

    private Patient cupPatientWithRun(Actor doc) throws Exception {
        Patient p = patient(doc, true, Sex.FEMALE);
        biopsy(p, "Metastatic adenocarcinoma.");
        petCt(p, "Liver lesions.");
        when(inferenceClient.predict(any())).thenReturn(new InferenceClient.PredictResponse("v0.1-test",
                Map.of("COLORECTAL", 0.5, "PANCREATOBILIARY", 0.3, "OVARY", 0.2),
                new InferenceClient.ModelOutput(Map.of("COLORECTAL", 0.5), 1.0), null, null, true, 10L));
        long v = body(post(doc, "/api/patients/{id}/cup/extract", null, p.getId())).get("caseVersion").asLong();
        long cv = body(post(doc, "/api/patients/{id}/cup/confirm", Map.of("version", v), p.getId())).get("caseVersion").asLong();
        post(doc, "/api/patients/{id}/cup/run", Map.of("version", cv), p.getId()).andExpect(status().isOk());
        return p;
    }

    private long caseVersion(Actor doc, Patient p) throws Exception {
        return body(get(doc, "/api/patients/{id}/cup", p.getId())).get("version").asLong();
    }

    // ---------------------------------------------------------------- CUP

    @Test
    void doctorCanDisagreeWithReasonAndGetExplanationAndBoardSummary() throws Exception {
        Actor doc = doctor();
        Patient p = cupPatientWithRun(doc);
        JsonNode explain = body(get(doc, "/api/patients/{id}/cup/explain", p.getId()).andExpect(status().isOk()));
        assertThat(explain.get("site").asText()).isEqualTo("Colorectal");
        assertThat(explain.get("supporting").toString()).contains("CK20 positive").contains("CDX2 positive");
        assertThat(explain.get("against").toString()).contains("CK7 positive");
        assertThat(explain.get("caveat").asText()).contains("not the model's internal reasoning");

        JsonNode summary = body(get(doc, "/api/patients/{id}/cup/board-summary", p.getId()).andExpect(status().isOk()));
        assertThat(summary.get("text").asText()).contains("v0.1-test").contains("demo data").doesNotContain(p.getFullName());

        long v = caseVersion(doc, p);
        post(doc, "/api/patients/{id}/cup/decision", Map.of("choice", "DIFFERENT", "site", "PROSTATE", "reason", "x", "version", v), p.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("site"));
        post(doc, "/api/patients/{id}/cup/decision", Map.of("choice", "DIFFERENT", "site", "PANCREATOBILIARY", "version", v), p.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("reason"));
        post(doc, "/api/patients/{id}/cup/decision", Map.of("choice", "DIFFERENT", "site", "PANCREATOBILIARY",
                        "reason", "CA 19-9 412 and pancreatic head mass on PET-CT", "version", v), p.getId())
                .andExpect(status().isCreated()).andExpect(jsonPath("$.choice").value("DIFFERENT"));

        // AI results cannot be struck out; they are superseded by a new decision instead
        Long predictionId = body(get(doc, "/api/patients/{id}/cup", p.getId())).get("latest").get("id").asLong();
        post(doc, "/api/patients/{id}/history/AI_RESULT/{e}/entered-in-error", Map.of("reason", "wrong"), p.getId(), predictionId)
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("AI_IMMUTABLE"));
        JsonNode hist = body(get(doc, "/api/patients/{id}/history?type=AI_RESULT", p.getId()));
        JsonNode e = hist.get("groups").get(0).get("entries").get(0);
        assertThat(e.get("modelVersion").asText()).isEqualTo("v0.1-test");
        assertThat(e.get("signed").asBoolean()).isTrue();
    }

    @Test
    void changingInputsAfterARunMarksTheResultOutOfDateAndBlocksDeciding() throws Exception {
        Actor doc = doctor();
        Patient p = cupPatientWithRun(doc);
        post(doc, "/api/patients/{id}/cup/extract", null, p.getId()).andExpect(status().isOk());
        JsonNode view = body(get(doc, "/api/patients/{id}/cup", p.getId()));
        assertThat(view.get("outOfDate").asBoolean()).isTrue();
        post(doc, "/api/patients/{id}/cup/decision", Map.of("choice", "AGREE", "version", view.get("version").asLong()), p.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("OUT_OF_DATE"));
    }

    // ---------------------------------------------------------------- tumour board with CUP consensus

    @Test
    void boardConsensusSupersedesTheDoctorsDecisionAndFurtherWorkupCarriesToNextBoard() throws Exception {
        Actor chair = doctor();
        Actor lead = doctor();
        Actor admin = admin();
        Patient p = cupPatientWithRun(lead);
        post(lead, "/api/patients/{id}/cup/decision", Map.of("choice", "BOARD", "version", caseVersion(lead, p)), p.getId())
                .andExpect(status().isCreated());

        Instant s1 = clock.instant().plus(Duration.ofDays(2));
        Instant s2 = clock.instant().plus(Duration.ofDays(9));
        long m1 = body(post(admin, "/api/board/meetings", Map.of("startsAt", s1.toString(), "endsAt", s1.plus(Duration.ofHours(1)).toString(),
                "chairUserId", chair.id()))).get("id").asLong();
        long m2 = body(post(admin, "/api/board/meetings", Map.of("startsAt", s2.toString(), "endsAt", s2.plus(Duration.ofHours(1)).toString(),
                "chairUserId", chair.id()))).get("id").asLong();
        JsonNode bc = body(post(admin, "/api/board/meetings/{id}/cases", Map.of("patientId", p.getId(), "question", "Primary?"), m1)
                .andExpect(status().isCreated()));
        assertThat(bc.get("aiSummary").asText()).contains("v0.1-test");
        assertThat(bc.get("aiModelVersion").asText()).isEqualTo("v0.1-test");
        post(admin, "/api/board/meetings/{id}/cases", Map.of("patientId", p.getId(), "question", "again"), m1).andExpect(status().isConflict());

        post(lead, "/api/board/meetings/{id}/start", null, m1).andExpect(status().isForbidden());
        JsonNode started = body(post(chair, "/api/board/meetings/{id}/start", null, m1).andExpect(status().isOk())
                .andExpect(jsonPath("$.cases[0].status").value("NOW")));
        // starting the meeting moved the case to NOW, which changed its version
        bc = started.get("cases").get(0);

        long caseId = bc.get("id").asLong();
        put(lead, "/api/board/cases/{id}/notes", Map.of("notes", "Discussed.", "version", bc.get("version").asLong() + 3), caseId)
                .andExpect(status().isConflict());
        JsonNode noted = body(put(lead, "/api/board/cases/{id}/notes", Map.of("notes", "Discussed.", "version", bc.get("version").asLong()), caseId)
                .andExpect(status().isOk()));

        JsonNode res = body(post(chair, "/api/board/cases/{id}/outcome", Map.of("consensusSite", "COLORECTAL", "plan", "FURTHER_WORKUP",
                "version", noted.get("version").asLong()), caseId).andExpect(status().isOk()));
        assertThat(res.get("decisionId").asLong()).isPositive();
        assertThat(res.get("carriedToCaseId").asLong()).isPositive();

        JsonNode cup = body(get(lead, "/api/patients/{id}/cup", p.getId()));
        assertThat(cup.get("activeDecision").get("choice").asText()).isEqualTo("BOARD_CONSENSUS");
        assertThat(cup.get("activeDecision").get("site").asText()).isEqualTo("COLORECTAL");
        assertThat(cup.get("decisions").size()).isEqualTo(2);
        assertThat(notificationTypes(lead)).contains("BOARD_OUTCOME");
        get(chair, "/api/board/meetings/{id}", m2).andExpect(jsonPath("$.cases[0].carriedFromId").value(caseId));

        post(chair, "/api/board/meetings/{id}/close", null, m1).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CLOSED"));
        post(admin, "/api/board/meetings/{id}/cases", Map.of("patientId", patient(lead, false, Sex.MALE).getId(), "question", "x"), m1)
                .andExpect(status().isUnprocessableEntity());
        get(nurse(), "/api/board/meetings").andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- Ask Utsho

    @Test
    void streamedAnswerSendsTokensThenCitations() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Potassium", "6.6", true, clock.instant());
        when(languageModelClient.complete(anyString(), anyString())).thenReturn("Potassium is 6.6 [1]. It is critical [1].");
        MvcResult started = mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .post("/api/patients/{id}/assistant/ask/stream", p.getId())
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doc.token())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"question\":\"potassium\"}"))
                .andReturn();
        String sse = mvc.perform(asyncDispatch(started)).andReturn().getResponse().getContentAsString();
        assertThat(sse).contains("event:token").contains("event:citations").contains("event:done").contains("\"found\":true");
    }

    @Test
    void languageModelDownGives503ButBriefStillWorks() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Sodium", "4.1", false, clock.instant());
        when(languageModelClient.complete(anyString(), anyString())).thenThrow(new AssistantUnavailableException(new RuntimeException("down")));
        post(doc, "/api/patients/{id}/assistant/ask", Map.of("question", "sodium"), p.getId())
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("$.code").value("ASSISTANT_UNAVAILABLE"));
        get(doc, "/api/patients/{id}/assistant/brief", p.getId()).andExpect(status().isOk());
    }

    // ---------------------------------------------------------------- patients, record, schedule

    @Test
    void searchDuplicatesNextMrnAndConfirmedPrimary() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, true, Sex.MALE);
        JsonNode hits = body(get(admin(), "/api/patients/search?q=" + p.getMrn()).andExpect(status().isOk()));
        assertThat(hits.get(0).get("mrn").asText()).isEqualTo(p.getMrn());
        get(admin(), "/api/patients/duplicates?name={n}&dob=1970-01-01", p.getFullName())
                .andExpect(jsonPath("$[0].matchedOn").isArray());
        get(admin(), "/api/patients/next-mrn").andExpect(jsonPath("$.mrn").value(org.hamcrest.Matchers.startsWith("PAT-")));
        Map<String, Object> primary = Map.of("site", "COLORECTAL", "method", "colonoscopy");
        post(nurse(), "/api/patients/{id}/confirmed-primary", primary, p.getId()).andExpect(status().isForbidden());
        post(doc, "/api/patients/{id}/confirmed-primary", primary, p.getId()).andExpect(status().is2xxSuccessful());
        assertThat(patients.findById(p.getId()).orElseThrow().getConfirmedPrimarySite().name()).isEqualTo("COLORECTAL");
    }

    @Test
    void treatmentTabProblemsMedicationsAndStopping() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        long problemId = body(post(doc, "/api/patients/{id}/problems", Map.of("name", "Hypertension"), p.getId())
                .andExpect(status().isCreated())).get("id").asLong();
        long medId = body(post(doc, "/api/patients/{id}/medications", Map.of("name", "Amlodipine", "dose", "5 mg", "problemId", problemId), p.getId())
                .andExpect(status().isCreated())).get("id").asLong();
        Patient other = patient(doc, false, Sex.MALE);
        post(doc, "/api/patients/{id}/medications", Map.of("name", "X", "problemId", problemId), other.getId())
                .andExpect(status().isUnprocessableEntity());
        post(nurse(), "/api/patients/{id}/problems", Map.of("name", "x"), p.getId()).andExpect(status().isForbidden());
        JsonNode tab = body(get(nurse(), "/api/patients/{id}/treatment", p.getId()).andExpect(status().isOk()));
        assertThat(tab.get("problems").get(0).toString()).contains("Amlodipine");
        post(nurse(), "/api/medications/{id}/stop", null, medId).andExpect(status().isForbidden());
        post(doc, "/api/medications/{id}/stop", null, medId).andExpect(status().isNoContent());
        assertThat(auditCount("STOP", "Medication", medId)).isEqualTo(1);
    }

    @Test
    void imagingPathologyNgsTabsAndSigningResults() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, true, Sex.MALE);
        Actor admin = admin();
        long imgId = body(post(admin, "/api/patients/{id}/imaging", Map.of("modality", "CT", "title", "CT chest", "impression", "No nodules."), p.getId())
                .andExpect(status().isCreated())).get("id").asLong();
        long pathId = body(post(admin, "/api/patients/{id}/pathology", Map.of("title", "Node biopsy", "ihc", Map.of("CK7", "POS", "SOX10", "NEG")), p.getId())
                .andExpect(status().isCreated())).get("id").asLong();
        post(admin, "/api/patients/{id}/pathology", Map.of("title", "x", "ihc", Map.of("MADE-UP", "POS")), p.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("UNKNOWN_MARKER"));
        get(doc, "/api/patients/{id}/imaging", p.getId()).andExpect(jsonPath("$[0].title").value("CT chest"));
        get(doc, "/api/patients/{id}/pathology", p.getId()).andExpect(jsonPath("$[0].title").value("Node biopsy"));
        get(doc, "/api/patients/{id}/ngs", p.getId()).andExpect(status().isOk());
        JsonNode before = body(get(doc, "/api/patients/{id}/results", p.getId()));
        assertThat(before.get("unreviewed").asInt()).isEqualTo(2);
        post(nurse(), "/api/results/imaging/{id}/sign", null, imgId).andExpect(status().isForbidden());
        post(doc, "/api/results/imaging/{id}/sign", null, imgId).andExpect(status().isNoContent());
        post(doc, "/api/results/pathology/{id}/sign", null, pathId).andExpect(status().isNoContent());
        post(doc, "/api/results/pathology/{id}/sign", null, pathId).andExpect(status().isConflict());
        assertThat(body(get(doc, "/api/patients/{id}/results", p.getId())).get("unreviewed").asInt()).isZero();
    }

    @Test
    void patientAppointmentsClinicListAndTodayClinic() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        Instant later = LocalDate.now(clock).atTime(23, 0).atZone(clock.getZone()).toInstant();
        Appointment a = appointment(p, doc, later, Appointment.VisitType.FOLLOW_UP);
        get(admin(), "/api/patients/{id}/appointments", p.getId()).andExpect(jsonPath("$[0].id").value(a.getId()));
        get(admin(), "/api/appointments/{id}", a.getId()).andExpect(jsonPath("$.appointmentNumber").value(a.getAppointmentNumber()));
        JsonNode clinicAdmin = body(get(admin(), "/api/schedule/clinic?doctorId={d}", doc.doctor().getId()));
        assertThat(clinicAdmin.get("rows").get(0).path("diagnosis").isMissingNode() || clinicAdmin.get("rows").get(0).get("diagnosis").isNull()).isTrue();
        JsonNode clinicDoc = body(get(doc, "/api/schedule/clinic"));
        assertThat(clinicDoc.get("rows").get(0).get("diagnosis").asText()).isEqualTo("Breast carcinoma");
        JsonNode today = body(get(doc, "/api/me/today"));
        assertThat(today.get("clinic").get(0).get("appointmentId").asLong()).isEqualTo(a.getId());
        patch(doc, "/api/appointments/{id}", Map.of("status", "checked_in", "version", a.getVersion()), a.getId())
                .andExpect(jsonPath("$.appointment.status").value("CHECKED_IN"));
        patch(doc, "/api/appointments/{id}", Map.of("status", "cancelled", "version", a.getVersion() + 1), a.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INVALID_TRANSITION"));
    }

    // ---------------------------------------------------------------- AI model card

    @Test
    void activatingAModelAndResearchExportOnlyHasConsentingPatientsWithoutIdentifiers() throws Exception {
        Actor admin = admin();
        Actor doc = doctor();
        Patient consenting = cupPatientWithRun(doc);
        consenting.setConsentResearch(true);
        patients.save(consenting);
        Patient refusing = cupPatientWithRun(doc);

        String export = get(admin, "/api/ai/research-export").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(export).contains("\"model_version\":\"v0.1-test\"")
                .doesNotContain(consenting.getFullName()).doesNotContain(consenting.getMrn()).doesNotContain(consenting.getMobile())
                .doesNotContain(refusing.getFullName());
        long consentingRows = export.lines().count();
        assertThat(consentingRows).isGreaterThanOrEqualTo(1);

        String v = "v7." + (System.nanoTime() % 100000);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart("/api/ai/models").param("version", v)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.token())).andExpect(status().isCreated());
        post(doc, "/api/ai/models/{v}/activate", null, v).andExpect(status().isForbidden());
        post(admin, "/api/ai/models/{v}/activate", null, v).andExpect(status().isOk()).andExpect(jsonPath("$.active").value(true));
        get(doc, "/api/ai/models/card").andExpect(jsonPath("$.version").value(v));
        JsonNode models = body(get(nurse(), "/api/ai/models"));
        assertThat(models.findValues("active").stream().filter(JsonNode::asBoolean).count()).isEqualTo(1);
        JsonNode usage = body(get(admin, "/api/ai/usage"));
        assertThat(usage.get("runs").asLong()).isGreaterThanOrEqualTo(2);
        assertThat(List.of(usage.get("runsByModelVersion").fieldNames().next())).isNotEmpty();
    }
}
