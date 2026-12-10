package com.Digi_Med.Hospital.Management.dtos;

import java.time.Instant;

/**
 * Where a value came from: the document type and id the frontend opens, its label and date.
 * type: NOTE, LAB, PATHOLOGY, IMAGING, NGS, DOCUMENT, BACKGROUND, AI_RESULT, GUIDELINE, MANUAL.
 */
public record SourceRef(String type, Long id, String label, Instant date, String author) {

    public static SourceRef manual(String label, Instant date, String author) {
        return new SourceRef("MANUAL", null, label, date, author);
    }
}
