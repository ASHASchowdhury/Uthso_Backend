package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screen 11: AI model card, usage, audit and exports. */
class AiModelIT extends IntegrationTest {

    @Test
    void releaseWithoutResultsShowsTestResultPlaceholders() throws Exception {
        Actor admin = admin();
        String version = "v9." + (System.nanoTime() % 100000);
        mvc.perform(multipart("/api/ai/models").param("version", version).param("activate", "true")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.token()))
                .andExpect(status().isCreated());
        JsonNode card = body(get(doctor(), "/api/ai/models/{v}/card", version).andExpect(status().isOk()));
        assertThat(card.get("metrics").get(0).get("value").asText()).isEqualTo("[TEST RESULT]");
        assertThat(card.get("syntheticData").asBoolean()).isTrue();
        assertThat(card.get("safeguards").toString()).contains("doctor confirms every input");
    }

    @Test
    void releaseWithResultsShowsMetrics() throws Exception {
        Actor admin = admin();
        String version = "v8." + (System.nanoTime() % 100000);
        MockMultipartFile results = new MockMultipartFile("results", "results.json", "application/json",
                "{\"synthetic\":true,\"metrics\":{\"top1_accuracy\":0.71,\"top3_accuracy\":0.9},\"per_site\":[{\"site\":\"LUNG\",\"n\":40,\"sensitivity\":0.8,\"precision\":0.75}]}"
                        .getBytes(StandardCharsets.UTF_8));
        mvc.perform(multipart("/api/ai/models").file(results).param("version", version)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.token())).andExpect(status().isCreated());
        get(nurse(), "/api/ai/models/{v}/card", version).andExpect(jsonPath("$.metrics[0].value").value("71%"))
                .andExpect(jsonPath("$.perSite[0].sensitivity").value("80%"));
        mvc.perform(multipart("/api/ai/models").file(results).param("version", version)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + admin.token())).andExpect(status().isConflict());
    }

    @Test
    void onlyAdminReleasesModelsAndReadsTheAuditLog() throws Exception {
        Actor doc = doctor();
        mvc.perform(multipart("/api/ai/models").param("version", "vx").header(HttpHeaders.AUTHORIZATION, "Bearer " + doc.token()))
                .andExpect(status().isForbidden());
        get(doc, "/api/ai/audit").andExpect(status().isForbidden());
        get(nurse(), "/api/ai/usage").andExpect(status().isForbidden());
        get(doc, "/api/ai/usage?mine=true").andExpect(status().isOk());
        get(admin(), "/api/ai/audit?action=LOGIN").andExpect(status().isOk()).andExpect(jsonPath("$.size").value(25));
    }

    @Test
    void auditCsvExportIsAuditedAndSafeForSpreadsheets() throws Exception {
        Actor admin = admin();
        String csv = get(admin, "/api/ai/audit/export.csv").andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertThat(csv).startsWith("id,at_utc,user_id");
        assertThat(jdbc.queryForObject("select count(*) from audit_events where action = 'EXPORT' and entity_type = 'AuditLog' and user_id = ?",
                Long.class, admin.id())).isEqualTo(1);
        get(admin, "/api/ai/research-export").andExpect(status().isOk());
        get(doctor(), "/api/ai/research-export").andExpect(status().isForbidden());
    }
}
