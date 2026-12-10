package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.InboxDtos;
import com.Digi_Med.Hospital.Management.models.Notification;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.Task;
import com.Digi_Med.Hospital.Management.models.User;

import java.time.LocalDate;
import java.util.List;

/** In-app notifications and tasks (tasks show on the owner's Today screen). */
public interface NotificationService {

    void notify(User recipient, Notification.Type type, Long patientId, String message, String link);

    Task createTask(User owner, Patient patient, String title, Task.Source source, String sourceRef, LocalDate due);

    List<InboxDtos.NotificationView> myNotifications(int limit);

    void markRead(Long notificationId);

    List<InboxDtos.TaskView> myOpenTasks();

    InboxDtos.TaskView completeTask(Long taskId);
}
