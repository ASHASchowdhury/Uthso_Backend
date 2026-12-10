package com.Digi_Med.Hospital.Management.dtos;

import java.time.Instant;
import java.time.LocalDate;

public final class InboxDtos {

    private InboxDtos() {
    }

    public record NotificationView(Long id, String type, String message, String link, Long patientId,
                                   Instant createdAt, boolean read) { }

    public record TaskView(Long id, String title, String source, String sourceRef, LocalDate dueDate,
                           boolean done, Long patientId, String patientName, String patientMrn) { }
}
