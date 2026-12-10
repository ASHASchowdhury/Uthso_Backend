package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.InboxDtos;
import com.Digi_Med.Hospital.Management.dtos.TodayDtos;
import com.Digi_Med.Hospital.Management.services.NotificationService;
import com.Digi_Med.Hospital.Management.services.TodayService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** Screen 1 (Today) plus the signed-in user's notifications and tasks. */
@RestController
@RequestMapping("/api/me")
@RequiredArgsConstructor
@Tag(name = "Today")
public class TodayController {

    private final TodayService todayService;
    private final NotificationService notificationService;

    @GetMapping("/today")
    @PreAuthorize("hasRole('DOCTOR')")
    @Operation(summary = "The doctor's day: urgent first, clinic, results to review, tasks, next tumour board")
    public TodayDtos.Today today() {
        return todayService.today();
    }

    @GetMapping("/notifications")
    public List<InboxDtos.NotificationView> notifications(@RequestParam(defaultValue = "30") int limit) {
        return notificationService.myNotifications(Math.max(1, Math.min(limit, 100)));
    }

    @PostMapping("/notifications/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void markRead(@PathVariable Long id) {
        notificationService.markRead(id);
    }

    @GetMapping("/tasks")
    public List<InboxDtos.TaskView> tasks() {
        return notificationService.myOpenTasks();
    }

    @PostMapping("/tasks/{id}/done")
    public InboxDtos.TaskView done(@PathVariable Long id) {
        return notificationService.completeTask(id);
    }
}
