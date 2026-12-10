package com.Digi_Med.Hospital.Management.dtos;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Ask Utsho side panel (screen 4). Every statement carries its source. */
public final class AssistantDtos {

    private AssistantDtos() {
    }

    public record Citation(int n, SourceRef source, String excerpt) { }

    /** found=false means the record does not contain the answer ("Not found in the record"). */
    public record Answer(String text, List<Citation> citations, boolean found, String disclaimer, Long logId,
                         Instant generatedAt) { }

    public record AskRequest(@NotBlank @Size(max = 1000) String question) { }

    public record BriefLine(String category, String text, boolean urgent, SourceRef source) { }

    public record Brief(Long patientId, List<BriefLine> lines, Instant generatedAt, String disclaimer) { }

    public record SymptomRequest(@NotBlank @Size(max = 1000) String symptoms) { }

    /** level: URGENT (same day), SOON (within 24-48 h), ROUTINE. Rule-based, from approved guidelines. */
    public record SymptomResult(String level, String levelLabel, List<String> advice, List<String> matchedRules,
                                List<Citation> citations, String disclaimer, Long analysisId) { }

    public record DraftNoteResult(Long noteId, String title, String text, boolean signed) { }
}
