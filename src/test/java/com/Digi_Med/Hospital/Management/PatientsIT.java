package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screens 2 (Patients) and 10 (Register). */
class PatientsIT extends IntegrationTest {

    private Map<String, Object> registration(Long leadDoctorId, String mobile, String nid) {
        Map<String, Object> r = new HashMap<>();
        r.put("fullName", "Rokeya Sultana " + System.nanoTime());
        r.put("nameBn", "রোকেয়া সুলতানা");
        r.put("dateOfBirth", "1980-02-10");
        r.put("sex", "FEMALE");
        r.put("nid", nid);
        r.put("bloodGroup", "B+");
        r.put("mobile", mobile);
        r.put("district", "Khulna");
        r.put("emergencyContactName", "Husband");
        r.put("emergencyContactPhone", "01812345678");
        r.put("messageLanguage", "BN");
        r.put("referralReason", "CUP_WORKUP");
        r.put("leadDoctorId", leadDoctorId);
        r.put("consentCare", true);
        r.put("consentResearch", false);
        r.put("consentSms", true);
        return r;
    }

    @Test
    void frontDeskRegistersPatientServerAssignsMrnAndNidIsEncrypted() throws Exception {
        Actor doc = doctor();
        Actor admin = admin();
        String nid = String.valueOf(1000000000L + (System.nanoTime() % 899999999L));
        var res = post(admin, "/api/patients", registration(doc.doctor().getId(), "01555" + String.format("%06d", System.nanoTime() % 1000000), nid))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.mrn").value(org.hamcrest.Matchers.startsWith("PAT-")));
        Long id = body(res).get("id").asLong();
        String stored = jdbc.queryForObject("select nid_encrypted from patients where id = ?", String.class, id);
        assertThat(stored).isNotNull().doesNotContain(nid);
        assertThat(auditCount("CREATE", "Patient", id)).isEqualTo(1);
        // shown masked afterwards
        get(admin, "/api/patients/{id}", id).andExpect(jsonPath("$.nidMasked").value(org.hamcrest.Matchers.endsWith(nid.substring(nid.length() - 4))))
                .andExpect(jsonPath("$.nidMasked").value(org.hamcrest.Matchers.not(nid)));
    }

    @Test
    void registrationRequiresCareConsentAndValidMobile() throws Exception {
        Actor doc = doctor();
        Map<String, Object> r = registration(doc.doctor().getId(), "12345", null);
        r.put("consentCare", false);
        post(admin(), "/api/patients", r).andExpect(status().isBadRequest()).andExpect(jsonPath("$.field").exists());
    }

    @Test
    void duplicatesFoundByMobile() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        get(admin(), "/api/patients/duplicates?mobile=" + p.getMobile())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].mrn").value(p.getMrn()));
    }

    @Test
    void listMasksPhonesForFrontDeskAndShowsFlagsToClinicians() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        lab(p, "Potassium", "6.6", true, clock.instant());
        JsonNode adminRow = body(get(admin(), "/api/patients?q=" + p.getMrn()).andExpect(status().isOk())).get("items").get(0);
        assertThat(adminRow.get("phone").asText()).endsWith(p.getMobile().substring(p.getMobile().length() - 4)).doesNotContain(p.getMobile());
        assertThat(adminRow.get("flags")).isEmpty();
        JsonNode docRow = body(get(doc, "/api/patients?tab=mine&q=" + p.getMrn())).get("items").get(0);
        assertThat(docRow.get("phone").asText()).isEqualTo(p.getMobile());
        assertThat(docRow.get("flags").get(0).get("type").asText()).isEqualTo("CRITICAL_LAB");
    }

    @Test
    void onlyDoctorsChangeClinicalFields() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        Map<String, Object> body = Map.of("allergies", "None known", "ecog", 1);
        patch(nurse(), "/api/patients/{id}/clinical", body, p.getId()).andExpect(status().isForbidden());
        patch(admin(), "/api/patients/{id}/clinical", body, p.getId()).andExpect(status().isForbidden());
        patch(doc, "/api/patients/{id}/clinical", body, p.getId()).andExpect(status().is2xxSuccessful());
    }

    @Test
    void pagingDefaultsTo25AndStaysFastWith5000Patients() throws Exception {
        Actor doc = doctor();
        String prefix = "Bulk" + System.nanoTime();
        List<Object[]> rows = new ArrayList<>();
        Timestamp now = Timestamp.from(clock.instant());
        for (int i = 0; i < 5000; i++) {
            rows.add(new Object[]{"PAT-B" + prefix.substring(prefix.length() - 6) + i, prefix + " Patient " + i, java.sql.Date.valueOf("1965-01-01"),
                    "MALE", "01700000000", "Dhaka", "Contact", "01800000000", doc.doctor().getId(), "SUSPECTED_CANCER", true, now});
        }
        jdbc.batchUpdate("insert into patients (mrn, full_name, date_of_birth, sex, mobile, district, emergency_contact_name, "
                + "emergency_contact_phone, lead_doctor_id, referral_reason, consent_care, created_at) values (?,?,?,?,?,?,?,?,?,?,?,?)", rows);

        get(doc, "/api/patients?tab=mine").andExpect(status().isOk()); // warm-up
        long t0 = System.nanoTime();
        JsonNode page = body(get(doc, "/api/patients?tab=mine&page=3").andExpect(status().isOk()));
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertThat(page.get("size").asInt()).isEqualTo(25);
        assertThat(page.get("items").size()).isEqualTo(25);
        assertThat(page.get("totalItems").asLong()).isGreaterThanOrEqualTo(5000);
        assertThat(ms).as("list page time in ms").isLessThan(2000);
    }
}
