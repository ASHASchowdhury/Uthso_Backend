package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.client.InferenceClient;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Document storage (screens 3, 8, 10) and NGS report upload (screen 5). */
class DocumentsAndNgsIT extends IntegrationTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0};

    private ResultActions upload(Actor a, Long patientId, MockMultipartFile file, String type) throws Exception {
        return mvc.perform(multipart("/api/patients/{id}/documents", patientId).file(file).param("type", type)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + a.token()));
    }

    @Test
    void frontDeskUploadsReferralAndOnlyClinicalStaffCanOpenIt() throws Exception {
        Actor doc = doctor();
        Actor admin = admin();
        Patient p = patient(doc, false, Sex.FEMALE);
        byte[] pdf = pdfOf(List.of("Referral letter", "Please assess for suspected malignancy."));
        JsonNode d = body(upload(admin, p.getId(), new MockMultipartFile("file", "referral.pdf", "application/pdf", pdf), "REFERRAL")
                .andExpect(status().isCreated()));
        long id = d.get("id").asLong();
        assertThat(d.get("contentType").asText()).isEqualTo("application/pdf");
        assertThat(auditCount("UPLOAD", "PatientDocument", id)).isEqualTo(1);

        byte[] back = get(doc, "/api/documents/{id}/content", id).andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(Arrays.equals(back, pdf)).isTrue();
        assertThat(auditCount("VIEW", "PatientDocument", id)).isEqualTo(1);
        get(admin, "/api/documents/{id}/content", id).andExpect(status().isForbidden());

        // the referral appears in history and as the first pathway step's source
        JsonNode hist = body(get(doc, "/api/patients/{id}/history?type=DOCUMENT", p.getId()));
        assertThat(hist.get("total").asInt()).isEqualTo(1);
        assertThat(hist.get("groups").get(0).get("entries").get(0).get("uploadedRecord").asBoolean()).isTrue();
        JsonNode summary = body(get(doc, "/api/patients/{id}/summary", p.getId()));
        assertThat(summary.get("pathway").get(0).get("source").get("id").asLong()).isEqualTo(id);
    }

    @Test
    void fileTypeIsCheckedFromTheBytesNotTheName() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        byte[] exe = "MZ\u0090\u0000 this is not a pdf".getBytes(StandardCharsets.ISO_8859_1);
        upload(nurse(), p.getId(), new MockMultipartFile("file", "report.pdf", "application/pdf", exe), "REPORT")
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("FILE_TYPE"));
        upload(nurse(), p.getId(), new MockMultipartFile("file", "photo.png", "image/png", PNG), "OUTSIDE_RECORD")
                .andExpect(status().isCreated()).andExpect(jsonPath("$.contentType").value("image/png"));
        upload(nurse(), p.getId(), new MockMultipartFile("file", "empty.pdf", "application/pdf", new byte[0]), "REPORT")
                .andExpect(status().isUnprocessableEntity());
        get(nurse(), "/api/patients/{id}/documents", p.getId()).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void ngsPdfUploadIsParsedStoredAsUnsignedResultAndOffersStage2() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, true, Sex.MALE);
        biopsy(p, "Adenocarcinoma.");
        when(inferenceClient.predict(any())).thenReturn(new InferenceClient.PredictResponse("v0.1-test",
                Map.of("COLORECTAL", 0.6, "PANCREATOBILIARY", 0.4), null, null, null, true, 50L));
        long v = body(post(doc, "/api/patients/{id}/cup/extract", null, p.getId())).get("caseVersion").asLong();
        long cv = body(post(doc, "/api/patients/{id}/cup/confirm", Map.of("version", v), p.getId())).get("caseVersion").asLong();
        post(doc, "/api/patients/{id}/cup/run", Map.of("version", cv), p.getId()).andExpect(status().isOk());

        byte[] pdf = pdfOf(List.of("NGS panel report", "KRAS p.G12D missense mutation detected", "APC c.4348C>T pathogenic variant",
                "BRAF not detected", "Tumour mutational burden: 6.0 mut/Mb", "MSI-high"));
        JsonNode r = body(mvc.perform(multipart("/api/patients/{id}/cup/ngs-upload", p.getId())
                        .file(new MockMultipartFile("file", "ngs.pdf", "application/pdf", pdf))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doc.token()))
                .andExpect(status().isCreated()));
        assertThat(r.get("genes").toString()).contains("KRAS").contains("APC").doesNotContain("BRAF");
        assertThat(r.get("tmb").asDouble()).isEqualTo(6.0);
        assertThat(r.get("msi").asText()).isEqualTo("MSI_H");
        assertThat(r.get("stage2RerunOffered").asBoolean()).isTrue();

        JsonNode ngs = body(get(doc, "/api/patients/{id}/ngs", p.getId()));
        assertThat(ngs.get(0).get("reviewed").asBoolean()).isFalse();
        // a nurse cannot upload NGS on the CUP screen; a non-PDF is refused
        mvc.perform(multipart("/api/patients/{id}/cup/ngs-upload", p.getId())
                        .file(new MockMultipartFile("file", "ngs.pdf", "application/pdf", pdf))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + nurse().token()))
                .andExpect(status().isForbidden());
        mvc.perform(multipart("/api/patients/{id}/cup/ngs-upload", p.getId())
                        .file(new MockMultipartFile("file", "ngs.png", "image/png", PNG))
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + doc.token()))
                .andExpect(status().isUnprocessableEntity());
    }
}
