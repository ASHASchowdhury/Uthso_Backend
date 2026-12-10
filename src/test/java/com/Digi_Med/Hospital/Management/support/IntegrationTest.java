package com.Digi_Med.Hospital.Management.support;

import com.Digi_Med.Hospital.Management.client.InferenceClient;
import com.Digi_Med.Hospital.Management.client.LanguageModelClient;
import com.Digi_Med.Hospital.Management.client.SmsGateway;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.security.AppUserPrincipal;
import com.Digi_Med.Hospital.Management.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.*;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Base for integration tests: full application, H2 in PostgreSQL mode with the real Flyway migrations,
 * real security (JWT) and real transactions. Only the two model services are mocked.
 * Tests create their own uniquely named data, so they can share one database.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public abstract class IntegrationTest {

    private static final AtomicInteger SEQ = new AtomicInteger(1000);

    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JwtService jwtService;
    @Autowired protected PasswordEncoder passwordEncoder;
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected Clock clock;
    @Autowired protected UserRepository users;
    @Autowired protected DoctorRepository doctors;
    @Autowired protected PatientRepository patients;
    @Autowired protected LabResultRepository labs;
    @Autowired protected PathologyReportRepository pathology;
    @Autowired protected ImagingReportRepository imaging;
    @Autowired protected ScheduleBlockRepository blocks;
    @Autowired protected AppointmentRepository appointments;

    @MockBean protected InferenceClient inferenceClient;
    @MockBean protected LanguageModelClient languageModelClient;
    @MockBean protected SmsGateway smsGateway;

    protected static final String PASSWORD = "Test-Password-1";

    // ------------------------------------------------------------------ people

    protected record Actor(User user, Doctor doctor, String token) {
        public Long id() {
            return user.getId();
        }
    }

    protected Actor doctor() {
        return doctor(false, "Medical Oncology");
    }

    protected Actor doctor(boolean unitHead, String unit) {
        int n = SEQ.incrementAndGet();
        User u = saveUser("doc" + n + "-" + UUID.randomUUID().toString().substring(0, 6) + "@test.local", "Dr. Test " + n, Role.DOCTOR);
        Doctor d = new Doctor();
        d.setUser(u);
        d.setFirstName("Test" + n);
        d.setLastName("Doctor");
        d.setSpecialization("Medical Oncology");
        d.setUnit(unit);
        d.setRoom("Room " + n);
        d.setUnitHead(unitHead);
        d.setLicenseNumber("BMDC-T-" + n + "-" + UUID.randomUUID().toString().substring(0, 4));
        d.setEmail(u.getEmail());
        doctors.save(d);
        return new Actor(u, d, token(u, d.getId()));
    }

    protected Actor nurse() {
        User u = saveUser("nurse" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6) + "@test.local", "Nurse Test", Role.NURSE);
        return new Actor(u, null, token(u, null));
    }

    protected Actor admin() {
        User u = saveUser("admin" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6) + "@test.local", "Admin Test", Role.ADMIN);
        return new Actor(u, null, token(u, null));
    }

    private User saveUser(String email, String name, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPassword(passwordEncoder.encode(PASSWORD));
        u.setFullName(name);
        u.setRole(role);
        u.setEnabled(true);
        u.setPhiAccess(role.isClinical());
        return users.save(u);
    }

    protected String token(User u, Long doctorId) {
        return jwtService.issue(new AppUserPrincipal(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), doctorId, u.getPassword(), true));
    }

    // ------------------------------------------------------------------ record data

    protected Patient patient(Actor lead, boolean cup, Sex sex) {
        int n = SEQ.incrementAndGet();
        Patient p = new Patient();
        p.setMrn("PAT-T" + n + UUID.randomUUID().toString().substring(0, 4));
        p.setFullName("Testpatient Uniquename" + n);
        p.setDateOfBirth(LocalDate.of(1970, 1, 1));
        p.setSex(sex);
        p.setMobile("0171" + String.format("%07d", n));
        p.setDistrict("Dhaka");
        p.setEmergencyContactName("Contact " + n);
        p.setEmergencyContactPhone("0181" + String.format("%07d", n));
        p.setLeadDoctor(lead.doctor());
        p.setReferralReason(cup ? Patient.ReferralReason.CUP_WORKUP : Patient.ReferralReason.CONFIRMED_CANCER_TREATMENT);
        p.setConsentCare(true);
        p.setConsentSms(true);
        p.setCup(cup);
        p.setDiagnosis(cup ? "Carcinoma of unknown primary" : "Breast carcinoma");
        p.setCarePhase(cup ? Patient.CarePhase.CUP_WORKUP : Patient.CarePhase.TREATMENT);
        return patients.save(p);
    }

    protected LabResult lab(Patient p, String test, String value, boolean critical, Instant at) {
        LabResult l = new LabResult();
        l.setPatient(p);
        l.setTestName(test);
        l.setValueText(value);
        l.setValueNumeric(Double.valueOf(value));
        l.setUnit("mmol/L");
        l.setRangeLow(3.5);
        l.setRangeHigh(5.1);
        l.setRangeText("3.5-5.1");
        l.setFlag(Double.parseDouble(value) > 5.1 ? LabResult.Flag.H : LabResult.Flag.NORMAL);
        l.setCritical(critical);
        l.setReportedAt(at);
        l.setSource("Test lab");
        return labs.save(l);
    }

    protected PathologyReport biopsy(Patient p, String text) {
        PathologyReport r = new PathologyReport();
        r.setPatient(p);
        r.setTitle("Liver core biopsy");
        r.setDiagnosisText(text);
        r.setReportedAt(clock.instant().minus(Duration.ofDays(5)));
        r.setSource("Test pathology");
        r.addIhc("CK7", IhcStatus.POS);
        r.addIhc("CK20", IhcStatus.POS);
        r.addIhc("TTF-1", IhcStatus.NEG);
        r.addIhc("CDX2", IhcStatus.POS);
        return pathology.save(r);
    }

    protected ImagingReport petCt(Patient p, String impression) {
        ImagingReport r = new ImagingReport();
        r.setPatient(p);
        r.setModality(ImagingReport.Modality.PET_CT);
        r.setTitle("Whole-body PET-CT");
        r.setImpression(impression);
        r.setReportedAt(clock.instant().minus(Duration.ofDays(2)));
        r.setSource("Test radiology");
        return imaging.save(r);
    }

    /** A clinic block on a weekday at least two days ahead. */
    protected ScheduleBlock clinicBlock(Actor doctor, LocalTime from, LocalTime to) {
        LocalDate day = LocalDate.now(clock).plusDays(2);
        while (day.getDayOfWeek() == DayOfWeek.FRIDAY || day.getDayOfWeek() == DayOfWeek.SATURDAY) {
            day = day.plusDays(1);
        }
        ScheduleBlock b = new ScheduleBlock();
        b.setDoctor(doctor.doctor());
        b.setStartAt(day.atTime(from).atZone(clock.getZone()).toInstant());
        b.setEndAt(day.atTime(to).atZone(clock.getZone()).toInstant());
        b.setType(ScheduleBlock.Type.CLINIC);
        b.setTitle("OPD clinic");
        return blocks.save(b);
    }

    protected long auditCount(String action, String entityType, Object entityId) {
        Long n = jdbc.queryForObject("select count(*) from audit_events where action = ? and entity_type = ? and entity_id = ?",
                Long.class, action, entityType, String.valueOf(entityId));
        return n == null ? 0 : n;
    }

    protected Appointment appointment(Patient p, Actor doc, Instant start, Appointment.VisitType type) {
        Appointment a = new Appointment();
        a.setPatient(p);
        a.setDoctor(doc.doctor());
        a.setStartAt(start);
        a.setEndAt(start.plus(Duration.ofMinutes(type.minutes())));
        a.setVisitType(type);
        a.setAppointmentNumber("APT-T-" + SEQ.incrementAndGet() + "-" + UUID.randomUUID().toString().substring(0, 6));
        return appointments.save(a);
    }

    protected List<String> notificationTypes(Actor a) {
        return jdbc.queryForList("select type from notifications where recipient_id = ? order by id", String.class, a.id());
    }

    /** A small real PDF with one line of text per entry. */
    protected static byte[] pdfOf(List<String> lines) throws Exception {
        try (org.apache.pdfbox.pdmodel.PDDocument doc = new org.apache.pdfbox.pdmodel.PDDocument();
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            org.apache.pdfbox.pdmodel.PDPage page = new org.apache.pdfbox.pdmodel.PDPage();
            doc.addPage(page);
            try (org.apache.pdfbox.pdmodel.PDPageContentStream cs = new org.apache.pdfbox.pdmodel.PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(14);
                cs.newLineAtOffset(50, 750);
                for (String l : lines) {
                    cs.showText(l);
                    cs.newLine();
                }
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        }
    }

    // ------------------------------------------------------------------ http

    protected ResultActions get(Actor a, String url, Object... vars) throws Exception {
        return mvc.perform(auth(MockMvcRequestBuilders.get(url, vars), a));
    }

    protected ResultActions post(Actor a, String url, Object body, Object... vars) throws Exception {
        return mvc.perform(withBody(auth(MockMvcRequestBuilders.post(url, vars), a), body));
    }

    protected ResultActions put(Actor a, String url, Object body, Object... vars) throws Exception {
        return mvc.perform(withBody(auth(MockMvcRequestBuilders.put(url, vars), a), body));
    }

    protected ResultActions patch(Actor a, String url, Object body, Object... vars) throws Exception {
        return mvc.perform(withBody(auth(MockMvcRequestBuilders.patch(url, vars), a), body));
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder b, Actor a) {
        return a == null ? b : b.header(HttpHeaders.AUTHORIZATION, "Bearer " + a.token());
    }

    private MockHttpServletRequestBuilder withBody(MockHttpServletRequestBuilder b, Object body) throws Exception {
        if (body == null) {
            return b;
        }
        return b.contentType(MediaType.APPLICATION_JSON).content(body instanceof String s ? s : json.writeValueAsString(body));
    }

    protected JsonNode body(ResultActions r) throws Exception {
        return json.readTree(r.andReturn().getResponse().getContentAsString());
    }
}
