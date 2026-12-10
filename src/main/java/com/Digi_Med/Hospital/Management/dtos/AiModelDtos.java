package com.Digi_Med.Hospital.Management.dtos;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Screen 11: AI model card, usage and audit. */
public final class AiModelDtos {

    private AiModelDtos() {
    }

    public static final String TEST_RESULT = "[TEST RESULT]";

    public record ModelSummary(Long id, String version, String status, String statusLine, boolean active, Instant releasedAt) { }

    /** value is the formatted number, or "[TEST RESULT]" when the release has no such metric. */
    public record Metric(String key, String label, String value, boolean placeholder) { }

    public record SiteMetric(String site, String label, String n, String sensitivity, String precision) { }

    public record Card(String version, String status, String statusLine, boolean active, Instant releasedAt, String purpose,
                       String intendedUse, List<String> notFor, Map<String, List<String>> inputs, List<String> outputs,
                       List<Metric> metrics, List<SiteMetric> perSite, String datasetNote, boolean syntheticData,
                       List<String> limitations, List<String> safeguards) { }

    public record Usage(Instant from, Instant to, long runs, long stage1Runs, long stage2Runs, long lowConfidenceRuns,
                        long modelsDisagreed, long decisions, long agreedWithAi, long differentFromAi, long sentToBoard,
                        long boardConsensus, String agreementRate, Map<String, Long> runsByModelVersion) { }

    public record AuditView(Long id, Instant at, Long userId, String username, String role, String action,
                            String entityType, String entityId, Long patientId, String details) { }
}
