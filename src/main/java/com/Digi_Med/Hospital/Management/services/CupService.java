package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.CupDtos;
import org.springframework.web.multipart.MultipartFile;

/**
 * CUP origin analysis. Flow: extract → (fix data) → confirm → run → doctor signs a decision.
 * The AI never runs on unconfirmed inputs and nothing it suggests enters the record unsigned.
 */
public interface CupService {

    CupDtos.CaseView caseView(Long patientId);

    /** Pulls inputs from the record (latest pathology/IHC, PET-CT, NGS) into a new input version. */
    CupDtos.CaseInputs extract(Long patientId);

    CupDtos.CaseInputs inputs(Long patientId);

    /** Corrections create a new version with a change list ("CK20: Pos -> Neg"); confirmation is reset. */
    CupDtos.CaseInputs updateInputs(Long patientId, CupDtos.UpdateInputsRequest request);

    CupDtos.CaseInputs confirm(Long patientId, CupDtos.VersionRequest request);

    /** Calls the model service (outside the database transaction). 503 AI_UNAVAILABLE if it is down. */
    CupDtos.PredictionView run(Long patientId, CupDtos.RunRequest request);

    CupDtos.DecisionView decide(Long patientId, CupDtos.DecisionRequest request);

    CupDtos.Explanation explain(Long patientId, Long predictionId);

    CupDtos.BoardSummary boardSummary(Long patientId);

    CupDtos.NgsUploadResult uploadNgs(Long patientId, MultipartFile file);
}
