package com.Digi_Med.Hospital.Management.dtos;

import com.Digi_Med.Hospital.Management.models.CancerSite;
import com.Digi_Med.Hospital.Management.models.IhcStatus;
import com.Digi_Med.Hospital.Management.models.MsiStatus;
import com.Digi_Med.Hospital.Management.models.ReviewDecision;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;

/** CUP origin analysis: Fix data (screen 6) and Ask Utsho CUP (screen 5). */
public final class CupDtos {

    private CupDtos() {
    }

    /** One IHC marker with the document it came from. */
    public record IhcInput(@NotBlank String marker, @NotNull IhcStatus status, SourceRef source) { }

    /**
     * Everything the models read. Each group keeps its source so every AI value can show where it came from.
     * Identifiers (name, MRN, NID, phone) are never part of the inputs.
     */
    public record CupInputs(Integer age, String sex,
                            @Valid List<IhcInput> ihc,
                            @Size(max = 20000) String pathologyText, SourceRef pathologySource,
                            @Size(max = 20000) String imagingText, SourceRef imagingSource,
                            List<String> genes, List<String> cnvs, List<String> fusions,
                            @DecimalMin("0") @DecimalMax("500") Double tmb, MsiStatus msi, List<String> signatures,
                            SourceRef ngsSource) {

        public boolean hasNgs() {
            return ngsSource != null || (genes != null && !genes.isEmpty()) || tmb != null || msi != null;
        }
    }

    public record InputVersionView(int versionNo, String origin, List<String> changes, String reason,
                                   String createdBy, Instant createdAt) { }

    /** Fix data screen. */
    public record CaseInputs(Long caseId, Long caseVersion, String status, int inputVersion, boolean confirmed,
                             String confirmedBy, Instant confirmedAt, CupInputs inputs, List<String> missing,
                             List<String> warnings, int stageAvailable, boolean outOfDate, boolean stage2RerunOffered,
                             List<InputVersionView> history) { }

    public record UpdateInputsRequest(@NotNull @Valid CupInputs inputs, @Size(max = 500) String reason, @NotNull Long version) { }

    public record VersionRequest(@NotNull Long version) { }

    /** stage: optional; 2 when NGS is in the confirmed inputs, else 1. */
    public record RunRequest(@NotNull Long version, Integer stage) { }

    public record SiteProbability(String site, String label, double probability, int percent) { }

    public record ModelPart(String name, boolean ran, String site, String siteLabel, Double probability, double weight,
                            String reads) { }

    public record PredictionView(Long id, Long caseId, int stage, String modelVersion, boolean demo, int inputVersion,
                                 List<SiteProbability> top3, List<String> siteSet, boolean referToBoard,
                                 ModelPart model1, ModelPart model2, String agreement, String agreementText,
                                 boolean lowConfidence, String uncertaintyText, List<String> removedSites,
                                 String maskedText, String runBy, Instant createdAt, Long latencyMs,
                                 List<SourceRef> sources, boolean signed) { }

    public record DecisionRequest(@NotNull ReviewDecision.Choice choice, CancerSite site,
                                  @Size(max = 500) String nextStep, @Size(max = 1000) String reason,
                                  Long predictionId, @NotNull Long version) { }

    public record DecisionView(Long id, String choice, String site, String siteLabel, String nextStep, Integer stage,
                               String modelVersion, String signedBy, Instant signedAt, Long supersedesId,
                               String reason, boolean active) { }

    /** Ask Utsho CUP full screen. */
    public record CaseView(Long caseId, Long patientId, String patientName, String mrn, int age, String sex,
                           String status, Long version, boolean outOfDate, boolean stage2RerunOffered,
                           RecordDtos.CupReadiness readiness, PredictionView latest, DecisionView activeDecision,
                           List<DecisionView> decisions, List<PredictionView> previousRuns) { }

    public record Explanation(Long predictionId, String site, List<String> supporting, List<String> against,
                              String caveat, List<SourceRef> sources) { }

    public record BoardSummary(Long caseId, String text, List<SourceRef> sources, String modelVersion) { }

    public record NgsUploadResult(Long documentId, Long ngsReportId, List<String> genes, List<String> cnvs,
                                  List<String> fusions, Double tmb, String msi, List<String> signatures,
                                  List<String> warnings, boolean stage2RerunOffered) { }
}
