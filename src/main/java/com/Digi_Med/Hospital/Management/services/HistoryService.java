package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.HistoryDtos;
import com.Digi_Med.Hospital.Management.models.BackgroundEntry;

import java.time.LocalDate;
import java.util.List;

public interface HistoryService {

    /** type: null/ALL or VISIT, LAB, IMAGING, PATHOLOGY, GENOMICS, AI_RESULT, DOCUMENT; from/to inclusive dates (Asia/Dhaka). */
    HistoryDtos.Timeline timeline(Long patientId, String type, LocalDate from, LocalDate to);

    List<HistoryDtos.BackgroundSection> background(Long patientId);

    HistoryDtos.BackgroundSection updateBackground(Long patientId, BackgroundEntry.Section section, String text);

    /** Never deletes: marks the entry "Entered in error" with a reason; it stays visible for audit. */
    void markEnteredInError(Long patientId, String type, Long entityId, String reason);
}
