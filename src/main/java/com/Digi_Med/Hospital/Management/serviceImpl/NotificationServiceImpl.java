package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.InboxDtos;
import com.Digi_Med.Hospital.Management.exception.ForbiddenOperationException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.Notification;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Task;
import com.Digi_Med.Hospital.Management.models.User;
import com.Digi_Med.Hospital.Management.repository.NotificationRepository;
import com.Digi_Med.Hospital.Management.repository.TaskRepository;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
public class NotificationServiceImpl implements NotificationService {

    private final NotificationRepository notifications;
    private final TaskRepository tasks;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    @Override
    @Transactional
    public void notify(User recipient, Notification.Type type, Long patientId, String message, String link) {
        Notification n = new Notification();
        n.setRecipient(recipient);
        n.setType(type);
        n.setPatientId(patientId);
        n.setMessage(message);
        n.setLink(link);
        notifications.save(n);
        audit.record("NOTIFY", "Notification", n.getId(), patientId, type + " to user " + recipient.getId());
    }

    @Override
    @Transactional
    public Task createTask(User owner, Patient patient, String title, Task.Source source, String sourceRef, LocalDate due) {
        Task t = new Task();
        t.setOwner(owner);
        t.setPatient(patient);
        t.setTitle(title);
        t.setSource(source);
        t.setSourceRef(sourceRef);
        t.setDueDate(due);
        t.setCreatedById(currentUser.find().map(u -> u.id()).orElse(null));
        tasks.save(t);
        audit.record("CREATE", "Task", t.getId(), patient == null ? null : patient.getId(),
                source + " task for user " + owner.getId() + ": " + title);
        return t;
    }

    @Override
    @Transactional(readOnly = true)
    public List<InboxDtos.NotificationView> myNotifications(int limit) {
        return notifications.findByRecipientIdOrderByCreatedAtDesc(currentUser.id(), PageRequest.of(0, Math.max(1, Math.min(limit, 100))))
                .stream().map(n -> new InboxDtos.NotificationView(n.getId(), n.getType().name(), n.getMessage(), n.getLink(),
                        n.getPatientId(), n.getCreatedAt(), n.getReadAt() != null)).toList();
    }

    @Override
    @Transactional
    public void markRead(Long notificationId) {
        Notification n = notifications.findById(notificationId).orElseThrow(() -> new NotFoundException("Notification", notificationId));
        if (!n.getRecipient().getId().equals(currentUser.id())) {
            throw new ForbiddenOperationException("This notification is not yours.");
        }
        if (n.getReadAt() == null) {
            n.setReadAt(clock.instant());
            audit.record("READ", "Notification", n.getId(), n.getPatientId(), null);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<InboxDtos.TaskView> myOpenTasks() {
        return tasks.findOpenForOwner(currentUser.id()).stream().map(NotificationServiceImpl::toView).toList();
    }

    @Override
    @Transactional
    public InboxDtos.TaskView completeTask(Long taskId) {
        Task t = tasks.findById(taskId).orElseThrow(() -> new NotFoundException("Task", taskId));
        if (!t.getOwner().getId().equals(currentUser.id())) {
            throw new ForbiddenOperationException("Only the task owner can complete it.");
        }
        t.setDone(true);
        t.setDoneAt(clock.instant());
        audit.record("COMPLETE", "Task", t.getId(), t.getPatient() == null ? null : t.getPatient().getId(), t.getTitle());
        return toView(t);
    }

    static InboxDtos.TaskView toView(Task t) {
        Patient p = t.getPatient();
        return new InboxDtos.TaskView(t.getId(), t.getTitle(), t.getSource().name(), t.getSourceRef(), t.getDueDate(),
                t.isDone(), p == null ? null : p.getId(), p == null ? null : p.getFullName(), p == null ? null : p.getMrn());
    }
}
