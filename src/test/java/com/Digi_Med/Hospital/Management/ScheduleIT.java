package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.ScheduleBlock;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Screen 9: schedule, free slots, booking, double-booking, status changes. */
class ScheduleIT extends IntegrationTest {

    private Map<String, Object> booking(Patient p, Actor doc, String start, String type) {
        Map<String, Object> m = new HashMap<>();
        m.put("patientId", p.getId());
        m.put("doctorId", doc.doctor().getId());
        m.put("start", start);
        m.put("visitType", type);
        m.put("sms", false);
        return m;
    }

    @Test
    void freeSlotsOnlyInsideClinicBlocksOnA15MinuteGrid() throws Exception {
        Actor doc = doctor();
        ScheduleBlock b = clinicBlock(doc, LocalTime.of(9, 0), LocalTime.of(10, 0));
        JsonNode slots = body(get(nurse(), "/api/schedule/free-slots?doctorId={d}&visitType=NEW_CONSULTATION&limit=10", doc.doctor().getId())
                .andExpect(status().isOk()));
        assertThat(slots.size()).isEqualTo(3); // 09:00, 09:15, 09:30 for a 30-minute visit
        assertThat(slots.get(0).get("start").asText()).isEqualTo(b.getStartAt().toString());
    }

    @Test
    void bookingOutsideAClinicSessionIsRejected() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        ScheduleBlock b = clinicBlock(doc, LocalTime.of(9, 0), LocalTime.of(10, 0));
        post(admin(), "/api/appointments", booking(p, doc, b.getEndAt().plus(Duration.ofHours(1)).toString(), "FOLLOW_UP"))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.code").value("NOT_A_CLINIC_SLOT"));
    }

    @Test
    void twoStaffBookingTheSameSlotAtOnceOneGets409SlotTaken() throws Exception {
        Actor doc = doctor();
        Patient p1 = patient(doc, false, Sex.FEMALE);
        Patient p2 = patient(doc, false, Sex.MALE);
        ScheduleBlock b = clinicBlock(doc, LocalTime.of(9, 0), LocalTime.of(10, 0));
        String start = b.getStartAt().toString();
        Actor a1 = admin();
        Actor a2 = nurse();
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<Integer>> results = new ArrayList<>();
        for (Object[] who : new Object[][]{{a1, p1}, {a2, p2}}) {
            results.add(pool.submit(() -> {
                go.await();
                return post((Actor) who[0], "/api/appointments", booking((Patient) who[1], doc, start, "FOLLOW_UP"))
                        .andReturn().getResponse().getStatus();
            }));
        }
        go.countDown();
        List<Integer> statuses = new ArrayList<>();
        for (Future<Integer> f : results) statuses.add(f.get(30, TimeUnit.SECONDS));
        pool.shutdown();
        assertThat(statuses).containsExactlyInAnyOrder(201, 409);
    }

    @Test
    void rescheduleNeedsCurrentVersionAndDnaOffersRebooking() throws Exception {
        Actor doc = doctor();
        Patient p = patient(doc, false, Sex.FEMALE);
        ScheduleBlock b = clinicBlock(doc, LocalTime.of(9, 0), LocalTime.of(11, 0));
        Actor admin = admin();
        JsonNode appt = body(post(admin, "/api/appointments", booking(p, doc, b.getStartAt().toString(), "FOLLOW_UP"))
                .andExpect(status().isCreated()));
        long id = appt.get("id").asLong();
        long version = appt.get("version").asLong();
        String later = b.getStartAt().plus(Duration.ofMinutes(30)).toString();
        patch(admin, "/api/appointments/{id}", Map.of("start", later, "version", version + 5), id)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("STALE_VERSION"));
        JsonNode moved = body(patch(admin, "/api/appointments/{id}", Map.of("start", later, "version", version), id)
                .andExpect(status().isOk()));
        assertThat(moved.get("appointment").get("start").asText()).isEqualTo(later);
        long v2 = moved.get("appointment").get("version").asLong();
        patch(admin, "/api/appointments/{id}", Map.of("status", "dna", "version", v2), id).andExpect(status().isOk())
                .andExpect(jsonPath("$.appointment.status").value("DNA"))
                .andExpect(jsonPath("$.rebookOffered").value(true));
        assertThat(auditCount("RESCHEDULE", "Appointment", id)).isEqualTo(1);
    }

    @Test
    void weekViewAndClinicListAndAdminOnlyBlocks() throws Exception {
        Actor doc = doctor();
        ScheduleBlock b = clinicBlock(doc, LocalTime.of(9, 0), LocalTime.of(13, 0));
        String blockDay = b.getStartAt().atZone(clock.getZone()).toLocalDate().toString();
        get(doc, "/api/schedule?weekStart={d}", blockDay).andExpect(status().isOk())
                .andExpect(jsonPath("$.days.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(5)))
                .andExpect(jsonPath("$.blocks.length()").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)));
        get(doc, "/api/schedule/clinic").andExpect(status().isOk());
        Map<String, Object> block = Map.of("doctorId", doc.doctor().getId(), "date", LocalDate.now(clock).plusDays(20).toString(),
                "startTime", "14:00", "endTime", "16:00", "type", "CLINIC", "title", "Extra clinic");
        post(doc, "/api/schedule/blocks", block).andExpect(status().isForbidden());
        post(admin(), "/api/schedule/blocks", block).andExpect(status().isCreated());
    }
}
