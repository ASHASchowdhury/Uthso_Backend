package com.Digi_Med.Hospital.Management.controller;

import com.Digi_Med.Hospital.Management.dtos.AssistantDtos;
import com.Digi_Med.Hospital.Management.services.AssistantService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.regex.Pattern;

/** Screen 4: Ask Utsho side panel. Clinical staff only. */
@RestController
@RequestMapping("/api/patients/{patientId}/assistant")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('DOCTOR','NURSE')")
@Tag(name = "Ask Utsho")
public class AssistantController {

    private static final Pattern SENTENCE = Pattern.compile("(?<=[.!?])\\s+");

    private final AssistantService assistantService;

    @GetMapping("/brief")
    @Operation(summary = "Pre-visit brief from the record, every line with its source")
    public AssistantDtos.Brief brief(@PathVariable Long patientId) {
        return assistantService.brief(patientId);
    }

    @PostMapping("/ask")
    @Operation(summary = "Question about this patient. Answers cite sources; otherwise 'Not found in the record.'")
    public AssistantDtos.Answer ask(@PathVariable Long patientId, @Valid @RequestBody AssistantDtos.AskRequest request) {
        return assistantService.ask(patientId, request.question());
    }

    /**
     * Same answer as /ask, delivered as server-sent events: "token" events (sentence by sentence),
     * then one "citations" event with the full answer, then "done". Errors arrive as an "error" event.
     */
    @PostMapping(value = "/ask/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter askStream(@PathVariable Long patientId, @Valid @RequestBody AssistantDtos.AskRequest request) throws IOException {
        SseEmitter emitter = new SseEmitter(60_000L);
        try {
            AssistantDtos.Answer answer = assistantService.ask(patientId, request.question());
            for (String part : SENTENCE.split(answer.text())) {
                emitter.send(SseEmitter.event().name("token").data(part + " "));
            }
            emitter.send(SseEmitter.event().name("citations").data(answer, MediaType.APPLICATION_JSON));
            emitter.send(SseEmitter.event().name("done").data(""));
            emitter.complete();
        } catch (RuntimeException e) {
            emitter.send(SseEmitter.event().name("error").data("Ask Utsho is unavailable, try again."));
            emitter.complete();
        }
        return emitter;
    }

    @PostMapping("/symptom-check")
    @Operation(summary = "Rule-based symptom triage (suggestions, not a diagnosis)")
    public AssistantDtos.SymptomResult symptomCheck(@PathVariable Long patientId, @Valid @RequestBody AssistantDtos.SymptomRequest request) {
        return assistantService.symptomCheck(patientId, request.symptoms());
    }

    @PostMapping("/draft-note")
    @PreAuthorize("hasRole('DOCTOR')")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Write the brief as an unsigned draft note")
    public AssistantDtos.DraftNoteResult draftNote(@PathVariable Long patientId) {
        return assistantService.draftNote(patientId);
    }
}
