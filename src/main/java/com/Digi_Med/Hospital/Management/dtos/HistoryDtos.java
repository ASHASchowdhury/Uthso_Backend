package com.Digi_Med.Hospital.Management.dtos;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** Patient history (screen 8): timeline and stable background. */
public final class HistoryDtos {

    private HistoryDtos() {
    }

    /**
     * One timeline entry. type: VISIT, LAB, IMAGING, PATHOLOGY, GENOMICS, AI_RESULT, DOCUMENT.
     * open = what the reader opens (entity type + id). Entered-in-error entries stay, struck through.
     */
    public record Entry(String key, String type, String typeLabel, Instant date, String title, String detail,
                        String author, String source, boolean uploadedRecord, boolean enteredInError,
                        String errorReason, String modelVersion, Boolean signed, SourceRef open, List<Long> entityIds) { }

    public record MonthGroup(String label, List<Entry> entries) { }

    public record Timeline(List<MonthGroup> groups, int total) { }

    public record BackgroundSection(String section, String label, String text, boolean highlighted,
                                    String updatedBy, Instant updatedAt) { }

    public record BackgroundUpdate(@NotNull @Size(max = 5000) String text) { }
}
