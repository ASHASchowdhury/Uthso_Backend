package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.config.AppProperties;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.AppointmentRepository;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.LabResultRepository;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NotificationService;
import com.Digi_Med.Hospital.Management.services.SmsService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Background jobs. Each item runs in its own transaction so one failure does not block the rest.
 * Disabled with utsho.jobs.enabled=false (tests, or a second application node).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "utsho.jobs.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class ClinicalJobs {

    private final LabResultRepository labs;
    private final DoctorRepository doctors;
    private final AppointmentRepository appointments;
    private final NotificationService notifications;
    private final SmsService smsService;
    private final AuditService audit;
    private final AppProperties props;
    private final PlatformTransactionManager txManager;
    private final Clock clock;

    /** A critical lab not acknowledged within 60 minutes goes to the unit head (and stays on the lead doctor's list). */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT1M")
    public void escalateCriticalResults() {
        Duration after = props.jobs().criticalEscalateAfter();
        Instant cutoff = clock.instant().minus(after);
        TransactionTemplate tx = new TransactionTemplate(txManager);
        List<Long> ids = tx.execute(s -> labs.findCriticalToEscalate(cutoff).stream().map(LabResult::getId).toList());
        for (Long id : ids) {
            try {
                tx.executeWithoutResult(s -> escalate(id, after));
            } catch (RuntimeException e) {
                log.error("Escalation failed for lab result {}", id, e);
            }
        }
    }

    void escalate(Long labId, Duration after) {
        LabResult l = labs.findById(labId).orElseThrow();
        if (l.getAcknowledgedAt() != null || l.getEscalatedAt() != null) {
            return;
        }
        Patient p = l.getPatient();
        Doctor lead = p.getLeadDoctor();
        Set<User> heads = new LinkedHashSet<>();
        if (lead.getUnit() != null) {
            doctors.findByUnitAndUnitHeadTrue(lead.getUnit()).forEach(d -> heads.add(d.getUser()));
        }
        if (heads.isEmpty()) {
            doctors.findByUnitHeadTrue().forEach(d -> heads.add(d.getUser()));
        }
        heads.removeIf(u -> u.getId().equals(lead.getUser().getId()) || !u.isEnabled());
        String msg = "Escalation: critical %s %s %s for %s (%s), lead %s, not acknowledged after %d min."
                .formatted(l.getTestName(), l.getValueText(), l.getUnit() == null ? "" : l.getUnit(), p.getFullName(), p.getMrn(),
                        lead.getFullName(), after.toMinutes());
        for (User head : heads) {
            notifications.notify(head, Notification.Type.CRITICAL_ESCALATION, p.getId(), msg, "/patients/" + p.getId() + "/results");
        }
        l.setEscalatedAt(clock.instant());
        audit.record("ESCALATE", "LabResult", l.getId(), p.getId(), heads.size() + " unit head(s) notified");
    }

    /** Daily SMS reminders for tomorrow's booked appointments. Date, time, place and doctor only: never the diagnosis. */
    @Scheduled(cron = "${utsho.sms.reminder-cron:0 0 18 * * *}", zone = "Asia/Dhaka")
    public void sendReminders() {
        ZoneId zone = clock.getZone();
        LocalDate tomorrow = LocalDate.now(clock).plusDays(1);
        Instant from = tomorrow.atStartOfDay(zone).toInstant();
        Instant to = tomorrow.plusDays(1).atStartOfDay(zone).toInstant();
        TransactionTemplate tx = new TransactionTemplate(txManager);
        List<Long> ids = tx.execute(s -> appointments.findNeedingReminder(from, to).stream()
                .filter(a -> a.getPatient().isConsentSms()).map(Appointment::getId).toList());
        int sent = 0;
        for (Long id : ids) {
            try {
                Boolean ok = tx.execute(s -> {
                    Appointment a = appointments.findById(id).orElseThrow();
                    boolean delivered = smsService.sendAppointment(a, true);
                    a.setReminderSentAt(clock.instant());
                    return delivered;
                });
                if (Boolean.TRUE.equals(ok)) sent++;
            } catch (RuntimeException e) {
                log.error("Reminder failed for appointment {}", id, e);
            }
        }
        log.info("SMS reminders for {}: {} due, {} sent", tomorrow, ids.size(), sent);
    }
}
