package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.client.InferenceClient;
import com.Digi_Med.Hospital.Management.exception.InferenceUnavailableException;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screens 5 (Ask Utsho CUP) and 6 (Fix data). */
class CupIT extends IntegrationTest {

    private static InferenceClient.PredictResponse stage1Response() {
        return new InferenceClient.PredictResponse("v0.1-test",
                Map.of("PANCREATOBILIARY", 0.55, "COLORECTAL", 0.25, "OVARY", 0.10, "LUNG", 0.05, "BREAST", 0.05),
                new InferenceClient.ModelOutput(Map.of("PANCREATOBILIARY", 0.55, "COLORECTAL", 0.25), 1.0), null, null, true, 120L);
    }

    private Patient readyCupPatient(Actor doc) {
        Patient p = patient(doc, true, Sex.MALE);
        biopsy(p, "Metastatic adenocarcinoma. Features suggest a pancreatic primary.");
        petCt(p, "FDG-avid liver lesions. No lung lesion.");
        return p;
    }

    private long extract(Actor doc, Patient p) throws Exception {
        return body(post(doc, "/api/patients/{id}/cup/extract", null, p.getId()).andExpect(status().isOk())).get("caseVersion").asLong();
    }

    @Test
    void aiCannotRunBeforeTheDoctorConfirmsInputs() throws Exception {
        Actor doc = doctor();
        Patient p = readyCupPatient(doc);
        long v = extract(doc, p);
        post(doc, "/api/patients/{id}/cup/run", Map.of("version", v), p.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("INPUTS_NOT_CONFIRMED"));
    }

    @Test
    void fullFlowMasksTextRemovesImpossibleSitesAndRecordsASignedDecision() throws Exception {
        Actor doc = doctor();
        Patient p = readyCupPatient(doc);
        when(inferenceClient.predict(any())).thenReturn(stage1Response());

        long v = extract(doc, p);
        JsonNode confirmed = body(post(doc, "/api/patients/{id}/cup/confirm", Map.of("version", v), p.getId()).andExpect(status().isOk()));
        assertThat(confirmed.get("confirmed").asBoolean()).isTrue();
        assertThat(confirmed.get("stageAvailable").asInt()).isEqualTo(1);

        JsonNode run = body(post(doc, "/api/patients/{id}/cup/run", Map.of("version", confirmed.get("caseVersion").asLong()), p.getId())
                .andExpect(status().isOk()));
        assertThat(run.get("modelVersion").asText()).isEqualTo("v0.1-test");
        assertThat(run.get("top3").get(0).get("site").asText()).isEqualTo("PANCREATOBILIARY");
        assertThat(run.get("top3").toString()).doesNotContain("OVARY");
        assertThat(run.get("agreement").asText()).isEqualTo("MODEL1_ONLY");
        assertThat(run.get("sources").size()).isGreaterThanOrEqualTo(1);
        assertThat(run.get("maskedText").asText()).contains("[MASKED]").doesNotContain("pancreatic primary");

        ArgumentCaptor<InferenceClient.PredictRequest> sent = ArgumentCaptor.forClass(InferenceClient.PredictRequest.class);
        verify(inferenceClient).predict(sent.capture());
        String wire = json.writeValueAsString(sent.getValue());
        assertThat(wire).doesNotContain(p.getFullName()).doesNotContain(p.getMrn()).doesNotContain(p.getMobile());
        assertThat(sent.getValue().allowedSites()).doesNotContain("OVARY");

        long caseVersion = body(get(doc, "/api/patients/{id}/cup", p.getId())).get("version").asLong();
        post(doc, "/api/patients/{id}/cup/decision", Map.of("choice", "AGREE", "nextStep", "EUS-guided biopsy of pancreas",
                "version", caseVersion), p.getId()).andExpect(status().isCreated())
                .andExpect(jsonPath("$.site").value("PANCREATOBILIARY"))
                .andExpect(jsonPath("$.modelVersion").value("v0.1-test"));
        JsonNode notes = body(get(doc, "/api/patients/{id}/notes", p.getId()));
        assertThat(notes.toString()).contains("CUP_DECISION");
        JsonNode view = body(get(doc, "/api/patients/{id}/cup", p.getId()));
        assertThat(view.get("status").asText()).isEqualTo("DECIDED");
        assertThat(view.get("latest").get("signed").asBoolean()).isTrue();

        // replacing a signed decision needs a reason
        post(doc, "/api/patients/{id}/cup/decision", Map.of("choice", "DIFFERENT", "site", "COLORECTAL", "version", view.get("version").asLong()), p.getId())
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.field").value("reason"));
    }

    @Test
    void correctingInputsRecordsTheChangeAndResetsConfirmation() throws Exception {
        Actor doc = doctor();
        Patient p = readyCupPatient(doc);
        extract(doc, p);
        JsonNode inputs = body(get(doc, "/api/patients/{id}/cup/inputs", p.getId()));
        ObjectNode in = (ObjectNode) inputs.get("inputs");
        for (JsonNode m : in.get("ihc")) {
            if (m.get("marker").asText().equals("CK20")) ((ObjectNode) m).put("status", "NEG");
        }
        Map<String, Object> req = Map.of("inputs", in, "reason", "Pathologist addendum", "version", inputs.get("caseVersion").asLong());
        JsonNode updated = body(put(doc, "/api/patients/{id}/cup/inputs", req, p.getId()).andExpect(status().isOk()));
        assertThat(updated.get("inputVersion").asInt()).isEqualTo(2);
        assertThat(updated.get("confirmed").asBoolean()).isFalse();
        assertThat(updated.get("history").get(0).get("changes").get(0).asText()).isEqualTo("CK20: Pos -> Neg");
        // stale version is rejected
        put(doc, "/api/patients/{id}/cup/inputs", req, p.getId()).andExpect(status().isConflict());
    }

    @Test
    void inferenceDownGives503AndIsAudited() throws Exception {
        Actor doc = doctor();
        Patient p = readyCupPatient(doc);
        when(inferenceClient.predict(any())).thenThrow(new InferenceUnavailableException(new RuntimeException("timeout")));
        long v = extract(doc, p);
        long cv = body(post(doc, "/api/patients/{id}/cup/confirm", Map.of("version", v), p.getId())).get("caseVersion").asLong();
        JsonNode err = body(post(doc, "/api/patients/{id}/cup/run", Map.of("version", cv), p.getId()).andExpect(status().isServiceUnavailable()));
        assertThat(err.get("code").asText()).isEqualTo("AI_UNAVAILABLE");
        assertThat(err.get("message").asText()).isEqualTo("AI is unavailable, try again");
        Long caseId = body(get(doc, "/api/patients/{id}/cup", p.getId())).get("caseId").asLong();
        assertThat(auditCount("AI_RUN_FAILED", "CupCase", caseId)).isEqualTo(1);
    }

    @Test
    void cupScreensAreDoctorOnly() throws Exception {
        Actor doc = doctor();
        Patient p = readyCupPatient(doc);
        for (Actor other : List.of(nurse(), admin())) {
            get(other, "/api/patients/{id}/cup", p.getId()).andExpect(status().isForbidden());
            post(other, "/api/patients/{id}/cup/extract", null, p.getId()).andExpect(status().isForbidden());
        }
    }

    @Test
    void ngsArrivingAfterStage1OffersStage2ReRun() throws Exception {
        Actor doc = doctor();
        Patient p = readyCupPatient(doc);
        when(inferenceClient.predict(any())).thenReturn(stage1Response());
        long v = extract(doc, p);
        long cv = body(post(doc, "/api/patients/{id}/cup/confirm", Map.of("version", v), p.getId())).get("caseVersion").asLong();
        post(doc, "/api/patients/{id}/cup/run", Map.of("version", cv), p.getId()).andExpect(status().isOk());
        post(admin(), "/api/patients/{id}/ngs", Map.of("genes", List.of("KRAS", "TP53", "SMAD4"), "tmb", 3.1, "msi", "MSS"), p.getId())
                .andExpect(status().isCreated());
        assertThat(body(get(doc, "/api/patients/{id}/cup", p.getId())).get("stage2RerunOffered").asBoolean()).isTrue();
        assertThat(body(get(doc, "/api/me/notifications")).toString()).contains("NGS_ARRIVED");
        assertThat(body(get(doc, "/api/me/today")).get("urgent").toString()).contains("STAGE2_RERUN");
    }
}
