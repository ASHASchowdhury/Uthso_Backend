package com.Digi_Med.Hospital.Management;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.models.Appointment;
import com.Digi_Med.Hospital.Management.models.LabResult;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Sex;
import com.Digi_Med.Hospital.Management.repository.AppointmentRepository;
import com.Digi_Med.Hospital.Management.serviceImpl.ClinicalJobs;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NotificationService;
import com.Digi_Med.Hospital.Management.services.SmsService;
import com.Digi_Med.Hospital.Management.support.IntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/** Background jobs: critical-lab escalation and SMS reminders (disabled on a timer in tests, run directly here). */
class JobsIT extends IntegrationTest {

    @Autowired AppointmentRepository appointmentRepository;
    @Autowired NotificationService notificationService;
    @Autowired SmsService smsService;
    @Autowired AuditService auditService;
    @Autowired AppProperties props;
    @Autowired PlatformTransactionManager txManager;

    ClinicalJobs jobs;

    @BeforeEach
    void setUp() {
        jobs = new ClinicalJobs(labs, doctors, appointmentRepository, notificationService, smsService, auditService, props, txManager, clock);
    }

    @Test
    void unacknowledgedCriticalAfter60MinutesGoesToTheUnitHeadOnce() throws Exception {
        String unit = "Unit-" + UUID.randomUUID().toString().substring(0, 8);
        Actor head = doctor(true, unit);
        Actor lead = doctor(false, unit);
        Patient p = patient(lead, false, Sex.FEMALE);
        LabResult old = lab(p, "Potassium", "6.9", true, clock.instant().minus(Duration.ofMinutes(75)));
        LabResult fresh = lab(p, "Sodium", "6.0", true, clock.instant().minus(Duration.ofMinutes(20)));
        LabResult acked = lab(p, "Calcium", "6.0", true, clock.instant().minus(Duration.ofMinutes(90)));
        post(lead, "/api/results/{id}/acknowledge", null, acked.getId());

        jobs.escalateCriticalResults();

        // other tests' old critical labs may also escalate to this head (fallback to any unit head), so count this patient only
        assertThat(escalations(head, p)).isEqualTo(1);
        assertThat(labs.findById(old.getId()).orElseThrow().getEscalatedAt()).isNotNull();
        assertThat(labs.findById(fresh.getId()).orElseThrow().getEscalatedAt()).isNull();
        assertThat(labs.findById(acked.getId()).orElseThrow().getEscalatedAt()).isNull();
        assertThat(auditCount("ESCALATE", "LabResult", old.getId())).isEqualTo(1);

        jobs.escalateCriticalResults(); // must not escalate twice
        assertThat(escalations(head, p)).isEqualTo(1);
        assertThat(notificationTypes(lead)).doesNotContain("CRITICAL_ESCALATION");
    }

    private long escalations(Actor to, Patient p) {
        return jdbc.queryForObject("select count(*) from notifications where recipient_id = ? and patient_id = ? and type = 'CRITICAL_ESCALATION'",
                Long.class, to.id(), p.getId());
    }

    @Test
    void reminderSmsGoesOnlyToConsentingPatientsAndNeverNamesTheDiagnosis() throws Exception {
        Actor doc = doctor();
        Patient consenting = patient(doc, false, Sex.FEMALE);
        consenting.setDiagnosis("Breast carcinoma, ER+/HER2-");
        consenting.setMessageLanguage(Patient.MessageLanguage.EN);
        patients.save(consenting);
        Patient noConsent = patient(doc, false, Sex.MALE);
        noConsent.setConsentSms(false);
        patients.save(noConsent);
        ZonedDateTime tomorrow = LocalDate.now(clock).plusDays(1).atTime(LocalTime.of(10, 30)).atZone(clock.getZone());
        Appointment a1 = appointment(consenting, doc, tomorrow.toInstant(), Appointment.VisitType.FOLLOW_UP);
        Appointment a2 = appointment(noConsent, doc, tomorrow.plusHours(1).toInstant(), Appointment.VisitType.FOLLOW_UP);
        reset(smsGateway);
        when(smsGateway.send(anyString(), anyString())).thenReturn(true);

        jobs.sendReminders();

        ArgumentCaptor<String> text = ArgumentCaptor.forClass(String.class);
        verify(smsGateway).send(eq(consenting.getMobile()), text.capture());
        verify(smsGateway, never()).send(eq(noConsent.getMobile()), anyString());
        // the hospital's own name ("DigiMed Cancer Centre") is the place, which the rule allows; check the rest
        String withoutPlace = text.getValue().replace(props.hospitalName(), "");
        assertThat(text.getValue()).contains(props.hospitalName());
        assertThat(withoutPlace).contains("Reminder").contains("10:30").contains(doc.doctor().getFullName())
                .doesNotContainIgnoringCase("carcinoma").doesNotContainIgnoringCase("breast").doesNotContainIgnoringCase("cancer");
        assertThat(appointmentRepository.findById(a1.getId()).orElseThrow().getReminderSentAt()).isNotNull();
        assertThat(appointmentRepository.findById(a2.getId()).orElseThrow().getReminderSentAt()).isNull();

        jobs.sendReminders(); // already reminded: no second SMS
        verify(smsGateway, times(1)).send(eq(consenting.getMobile()), anyString());
    }

    @Test
    void banglaSmsUsesBanglaDigitsAndNoDiagnosis() {
        Actor doc = doctor();
        Patient p = patient(doc, true, Sex.MALE);
        Appointment a = appointment(p, doc, LocalDate.now(clock).plusDays(3).atTime(9, 15).atZone(clock.getZone()).toInstant(),
                Appointment.VisitType.RESULTS_DISCUSSION);
        String text = smsService.appointmentText(a, false);
        assertThat(text).contains("০৯:১৫").doesNotContain("9:15").doesNotContainIgnoringCase("carcinoma").doesNotContain("unknown primary");
        assertThat(List.of(text)).allMatch(t -> t.contains(a.getAppointmentNumber()));
    }
}
