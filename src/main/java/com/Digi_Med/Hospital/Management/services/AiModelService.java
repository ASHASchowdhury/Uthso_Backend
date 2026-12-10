package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.AiModelDtos;
import com.Digi_Med.Hospital.Management.dtos.PageResponse;
import com.Digi_Med.Hospital.Management.models.AiModelVersion;

import java.io.Writer;
import java.time.LocalDate;
import java.util.List;

public interface AiModelService {

    List<AiModelDtos.ModelSummary> models();

    /** version null = the active model. */
    AiModelDtos.Card card(String version);

    /** Registers a release from the evaluation results.json produced by the model team. */
    AiModelDtos.ModelSummary release(String version, AiModelVersion.Status status, String statusLine, String purpose,
                                     byte[] resultsJson, boolean activate);

    AiModelDtos.ModelSummary activate(String version);

    AiModelDtos.Usage usage(LocalDate from, LocalDate to, boolean mineOnly);

    PageResponse<AiModelDtos.AuditView> audit(Long patientId, Long userId, String action, LocalDate from, LocalDate to, int page, int size);

    void exportAuditCsv(LocalDate from, LocalDate to, Writer out);

    /** De-identified CUP cases of patients who gave research consent, as JSON lines. */
    void exportResearch(Writer out);
}
