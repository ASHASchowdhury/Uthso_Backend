package com.Digi_Med.Hospital.Management.config;

import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.*;
import com.Digi_Med.Hospital.Management.util.NidCrypto;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.*;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * Fictional demo data, only with the "demo" profile (never in production). Runs once on an empty database.
 * All users share the password in UTSHO_DEMO_PASSWORD (default "ChangeMe-Demo1").
 */
@Slf4j
@Component
@Profile("demo")
@RequiredArgsConstructor
public class DemoDataSeeder implements ApplicationRunner {

    private final UserRepository users;
    private final DoctorRepository doctors;
    private final PatientRepository patients;
    private final LabResultRepository labs;
    private final PathologyReportRepository pathology;
    private final ImagingReportRepository imaging;
    private final ScheduleBlockRepository blocks;
    private final AppointmentRepository appointments;
    private final TumourBoardMeetingRepository meetings;
    private final BoardCaseRepository boardCases;
    private final AiModelVersionRepository modelVersions;
    private final GuidelineDocumentRepository guidelines;
    private final BackgroundEntryRepository background;
    private final ProblemRepository problems;
    private final MedicationRepository medications;
    private final PasswordEncoder passwordEncoder;
    private final NidCrypto nidCrypto;
    private final AppProperties props;
    private final Clock clock;

    @Value("${UTSHO_DEMO_PASSWORD:ChangeMe-Demo1}")
    private String demoPassword;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.findByEmailIgnoreCase("admin@utsho.local").isPresent()) {
            log.info("Demo data already present");
            return;
        }
        ZoneId zone = clock.getZone();
        Instant now = clock.instant();

        User admin = user("admin@utsho.local", "Front Desk Admin", Role.ADMIN);
        User nurseUser = user("nurse@utsho.local", "Sister Nasrin Akter", Role.NURSE);
        Doctor rahim = doctor("dr.rahim@utsho.local", "Rahim", "Chowdhury", "Medical Oncology", "Medical Oncology", "Room 304", true, "BMDC-A-10001");
        Doctor sultana = doctor("dr.sultana@utsho.local", "Sultana", "Haque", "Medical Oncology", "Medical Oncology", "Room 306", false, "BMDC-A-10002");
        Doctor kamal = doctor("dr.kamal@utsho.local", "Kamal", "Hossain", "Radiation Oncology", "Radiation Oncology", "Room 210", true, "BMDC-A-10003");

        Patient p1 = patient("Fatema Begum", "ফাতেমা বেগম", LocalDate.of(1968, 3, 14), Sex.FEMALE, "01711000001", "Dhaka", sultana,
                Patient.ReferralReason.CONFIRMED_CANCER_TREATMENT, false, "Breast carcinoma, ER+/HER2-", "Stage IIB", Patient.CarePhase.TREATMENT);
        Patient p2 = patient("Abdul Karim", "আব্দুল করিম", LocalDate.of(1959, 7, 2), Sex.MALE, "01811000002", "Chattogram", rahim,
                Patient.ReferralReason.CONFIRMED_CANCER_TREATMENT, false, "Non-small cell lung cancer, adenocarcinoma", "Stage IV", Patient.CarePhase.TREATMENT);
        Patient p3 = patient("Shirin Akter", "শিরিন আক্তার", LocalDate.of(1975, 11, 23), Sex.FEMALE, "01911000003", "Sylhet", sultana,
                Patient.ReferralReason.SUSPECTED_CANCER, false, null, null, Patient.CarePhase.WORKUP);
        Patient arif = patient("Arif Rahman", "আরিফ রহমান", LocalDate.of(1971, 5, 9), Sex.MALE, "01611000004", "Rajshahi", rahim,
                Patient.ReferralReason.CUP_WORKUP, true, "Carcinoma of unknown primary", "IV (liver, nodes)", Patient.CarePhase.CUP_WORKUP);
        arif.setNid("1990123456789");
        arif.setNidHash(nidCrypto.hash("1990123456789"));
        arif.setAllergies("Penicillin (rash)");
        arif.setEcog(1);
        arif.setCurrentStep("CUP work-up");

        // Arif Rahman: Day-0 CUP work-up, NGS not in yet
        PathologyReport bx = new PathologyReport();
        bx.setPatient(arif);
        bx.setTitle("Liver core biopsy");
        bx.setSpecimen("Liver, segment VI, core biopsy");
        bx.setDiagnosisText("Metastatic adenocarcinoma. Morphology is in keeping with a pancreatobiliary or upper GI primary.");
        bx.setReportText("Cores of liver infiltrated by moderately differentiated adenocarcinoma forming glands. No hepatocellular differentiation.");
        bx.setPathologistName("Dr. Nusrat Jahan");
        bx.setReportedAt(now.minus(Duration.ofDays(6)));
        bx.setSource("DigiMed pathology");
        for (String m : props.cup().ihcMarkers()) {
            IhcStatus st = switch (m) {
                case "CK7", "CK20" -> IhcStatus.POS;
                case "TTF-1", "Napsin A", "GATA3", "PAX8", "PSA", "NKX3.1", "SOX10" -> IhcStatus.NEG;
                case "CDX2" -> IhcStatus.POS;
                default -> IhcStatus.NOT_TESTED;
            };
            bx.addIhc(m, st);
        }
        pathology.save(bx);
        ImagingReport pet = new ImagingReport();
        pet.setPatient(arif);
        pet.setModality(ImagingReport.Modality.PET_CT);
        pet.setTitle("Whole-body PET-CT");
        pet.setImpression("Multiple FDG-avid liver lesions and portocaval nodes. Bulky pancreatic head, suspicious for primary. No lung lesion.");
        pet.setReportText("Liver: several FDG-avid lesions, largest 3.4 cm in segment VI (SUVmax 9.1). Portocaval and peripancreatic nodes FDG-avid.");
        pet.setAuthorName("Dr. Imran Kabir");
        pet.setReportedAt(now.minus(Duration.ofDays(3)));
        pet.setSource("DigiMed radiology");
        imaging.save(pet);
        lab(arif, "CA 19-9", "Tumour markers", "412", 412.0, "U/mL", null, 37.0, "<37", false, now.minus(Duration.ofDays(4)));
        lab(arif, "CEA", "Tumour markers", "18.2", 18.2, "ng/mL", null, 5.0, "<5", false, now.minus(Duration.ofDays(4)));
        lab(arif, "Bilirubin", "LFT", "2.1", 2.1, "mg/dL", 0.2, 1.2, "0.2-1.2", false, now.minus(Duration.ofDays(1)));
        lab(arif, "Potassium", "Electrolytes", "6.4", 6.4, "mmol/L", 3.5, 5.1, "3.5-5.1", true, now.minus(Duration.ofMinutes(25)));
        bg(arif, BackgroundEntry.Section.FAMILY, "Father had stomach cancer at 64.");
        bg(arif, BackgroundEntry.Section.SOCIAL, "Ex-smoker, 20 pack-years. Teacher.");
        Problem pr = new Problem();
        pr.setPatient(arif);
        pr.setName("Type 2 diabetes");
        problems.save(pr);
        Medication med = new Medication();
        med.setPatient(arif);
        med.setProblem(pr);
        med.setName("Metformin");
        med.setDose("500 mg");
        med.setFrequency("twice daily");
        med.setRoute("oral");
        med.setStartDate(LocalDate.now(clock).minusYears(3));
        medications.save(med);

        lab(p2, "Haemoglobin", "FBC", "9.8", 9.8, "g/dL", 13.0, 17.0, "13-17", false, now.minus(Duration.ofDays(2)));
        lab(p1, "Neutrophils", "FBC", "1.2", 1.2, "x10^9/L", 2.0, 7.5, "2.0-7.5", false, now.minus(Duration.ofDays(1)));
        bg(p1, BackgroundEntry.Section.FAMILY, "Mother had breast cancer at 52.");

        // schedule: Sun-Thu clinics this week and next, a Wednesday board
        LocalDate sunday = LocalDate.now(clock).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY));
        for (int week = 0; week < 2; week++) {
            for (int d = 0; d < 5; d++) {
                LocalDate day = sunday.plusWeeks(week).plusDays(d);
                for (Doctor doc : List.of(rahim, sultana)) {
                    block(doc, day, LocalTime.of(9, 0), LocalTime.of(13, 0), ScheduleBlock.Type.CLINIC, "OPD clinic", doc.getRoom());
                    block(doc, day, LocalTime.of(14, 0), LocalTime.of(15, 0), d == 3 ? ScheduleBlock.Type.BOARD : ScheduleBlock.Type.WARD,
                            d == 3 ? "Tumour board" : "Ward round", d == 3 ? "Board room, 5th floor" : "Ward 5B");
                }
            }
        }
        LocalDate today = LocalDate.now(clock);
        if (today.getDayOfWeek() != DayOfWeek.FRIDAY && today.getDayOfWeek() != DayOfWeek.SATURDAY) {
            appt(arif, rahim, today, LocalTime.of(10, 0), Appointment.VisitType.RESULTS_DISCUSSION, "Discuss biopsy and PET-CT", admin);
            appt(p2, rahim, today, LocalTime.of(11, 0), Appointment.VisitType.CHEMO_REVIEW, "Cycle 3 review", admin);
            appt(p3, sultana, today, LocalTime.of(9, 30), Appointment.VisitType.NEW_CONSULTATION, "New referral", admin);
        }

        TumourBoardMeeting board = new TumourBoardMeeting();
        LocalDate boardDay = sunday.plusDays(3).isBefore(today) ? sunday.plusWeeks(1).plusDays(3) : sunday.plusDays(3);
        board.setStartsAt(boardDay.atTime(14, 0).atZone(zone).toInstant());
        board.setEndsAt(boardDay.atTime(15, 0).atZone(zone).toInstant());
        board.setRoom("Board room, 5th floor");
        board.setChair(kamal.getUser());
        attendee(board, kamal.getUser(), "Radiation Oncology", true);
        attendee(board, rahim.getUser(), "Medical Oncology", false);
        attendee(board, sultana.getUser(), "Medical Oncology", false);
        attendee(board, nurseUser, "Oncology nursing", false);
        meetings.save(board);
        BoardCase bc = new BoardCase();
        bc.setMeeting(board);
        bc.setPatient(arif);
        bc.setQuestion("Most likely primary and first-line plan while NGS is awaited?");
        bc.setAgendaTag("CUP");
        bc.setOrderIndex(1);
        bc.setPresentedBy(rahim.getUser());
        bc.setKeyFindings("CK7+/CK20+/CDX2+, TTF-1-. PET-CT: liver and portocaval nodes, bulky pancreatic head. CA 19-9 412.");
        boardCases.save(bc);

        AiModelVersion v = new AiModelVersion();
        v.setVersion("v0.1-demo");
        v.setStatus(AiModelVersion.Status.RESEARCH_PROTOTYPE);
        v.setStatusLine("Research prototype. Not clinically validated. Demo data only.");
        v.setPurpose("Suggest the primary site of carcinoma of unknown primary from routine work-up.");
        v.setResultsJson("{}"); // no evaluation uploaded: the model card shows [TEST RESULT]
        v.setActive(true);
        v.setReleasedAt(now);
        v.setUploadedById(admin.getId());
        modelVersions.save(v);

        GuidelineDocument g = new GuidelineDocument();
        g.setCode("DEMO-CUP-WORKUP");
        g.setTitle("CUP work-up (demo text, replace with approved local guideline)");
        g.setDocVersion("0.1");
        g.setContent("""
                Initial work-up of suspected carcinoma of unknown primary includes history and examination, FBC, renal and liver function, calcium, LDH, and CT of chest, abdomen and pelvis.

                Biopsy the most accessible lesion. Request an IHC panel starting with CK7 and CK20, then site-specific markers guided by the pattern.

                PET-CT is recommended when a single site of metastasis is found or when the primary is not found on CT.

                Discuss every CUP case at the tumour board. Do not delay treatment for a fit patient while waiting for NGS when a likely primary is identified.""");
        g.setApproved(true);
        g.setApprovedBy("Demo governance group");
        g.setApprovedAt(now);
        guidelines.save(g);

        log.warn("Demo data created: users admin@, nurse@, dr.rahim@, dr.sultana@, dr.kamal@utsho.local. Fictional patients; never use in production.");
    }

    private User user(String email, String name, Role role) {
        User u = new User();
        u.setEmail(email);
        u.setPassword(passwordEncoder.encode(demoPassword));
        u.setFullName(name);
        u.setRole(role);
        u.setEnabled(true);
        u.setPhiAccess(role.isClinical());
        return users.save(u);
    }

    private Doctor doctor(String email, String first, String last, String specialty, String unit, String room, boolean head, String license) {
        User u = user(email, "Dr. " + first + " " + last, Role.DOCTOR);
        Doctor d = new Doctor();
        d.setUser(u);
        d.setFirstName(first);
        d.setLastName(last);
        d.setSpecialization(specialty);
        d.setUnit(unit);
        d.setDepartment("Oncology");
        d.setRoom(room);
        d.setUnitHead(head);
        d.setLicenseNumber(license);
        d.setEmail(email);
        return doctors.save(d);
    }

    private Patient patient(String name, String nameBn, LocalDate dob, Sex sex, String mobile, String district, Doctor lead,
                            Patient.ReferralReason reason, boolean cup, String diagnosis, String stage, Patient.CarePhase phase) {
        Patient p = new Patient();
        p.setMrn("PAT-%04d".formatted(patients.nextMrnNumber()));
        p.setFullName(name);
        p.setNameBn(nameBn);
        p.setDateOfBirth(dob);
        p.setSex(sex);
        p.setMobile(mobile);
        p.setDistrict(district);
        p.setEmergencyContactName("Family member");
        p.setEmergencyContactPhone("01900000000");
        p.setLeadDoctor(lead);
        p.setReferralReason(reason);
        p.setReferredBy("Outside referral");
        p.setConsentCare(true);
        p.setConsentSms(true);
        p.setCup(cup);
        p.setDiagnosis(diagnosis);
        p.setStage(stage);
        p.setCarePhase(phase);
        return patients.save(p);
    }

    private void lab(Patient p, String test, String panel, String text, Double value, String unit, Double lo, Double hi, String range,
                     boolean critical, Instant at) {
        LabResult l = new LabResult();
        l.setPatient(p);
        l.setTestName(test);
        l.setPanel(panel);
        l.setValueText(text);
        l.setValueNumeric(value);
        l.setUnit(unit);
        l.setRangeLow(lo);
        l.setRangeHigh(hi);
        l.setRangeText(range);
        l.setFlag(value == null ? LabResult.Flag.NORMAL : hi != null && value > hi ? LabResult.Flag.H : lo != null && value < lo ? LabResult.Flag.L : LabResult.Flag.NORMAL);
        l.setCritical(critical);
        l.setReportedAt(at);
        l.setSource("DigiMed laboratory");
        labs.save(l);
    }

    private void bg(Patient p, BackgroundEntry.Section s, String text) {
        BackgroundEntry b = new BackgroundEntry();
        b.setPatient(p);
        b.setSection(s);
        b.setText(text);
        background.save(b);
    }

    private void block(Doctor d, LocalDate day, LocalTime from, LocalTime to, ScheduleBlock.Type type, String title, String location) {
        ScheduleBlock b = new ScheduleBlock();
        b.setDoctor(d);
        b.setStartAt(day.atTime(from).atZone(clock.getZone()).toInstant());
        b.setEndAt(day.atTime(to).atZone(clock.getZone()).toInstant());
        b.setType(type);
        b.setTitle(title);
        b.setLocation(location);
        blocks.save(b);
    }

    private void appt(Patient p, Doctor d, LocalDate day, LocalTime at, Appointment.VisitType type, String reason, User bookedBy) {
        Appointment a = new Appointment();
        a.setPatient(p);
        a.setDoctor(d);
        a.setStartAt(day.atTime(at).atZone(clock.getZone()).toInstant());
        a.setEndAt(a.getStartAt().plus(Duration.ofMinutes(type.minutes())));
        a.setVisitType(type);
        a.setReason(reason);
        a.setBookedById(bookedBy.getId());
        a.setAppointmentNumber("APT-" + day.getYear() + "-" + String.format("%05d", appointments.nextNumber()));
        appointments.save(a);
    }

    private static void attendee(TumourBoardMeeting m, User u, String specialty, boolean chair) {
        BoardAttendee a = new BoardAttendee();
        a.setMeeting(m);
        a.setUser(u);
        a.setSpecialty(specialty);
        a.setChair(chair);
        m.getAttendees().add(a);
    }
}
