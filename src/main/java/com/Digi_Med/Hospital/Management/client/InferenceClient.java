package com.Digi_Med.Hospital.Management.client;

import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;

import java.util.List;
import java.util.Map;

/**
 * The CUP model service (FastAPI, POST /v1/predict) running on the hospital's own servers.
 * Throws InferenceUnavailableException ("AI is unavailable, try again") on timeout or error.
 */
public interface InferenceClient {

    PredictResponse predict(PredictRequest request);

    /** No identifiers: age, sex, masked text and coded findings only. Site keys are CancerSite names. */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record PredictRequest(int stage, String sex, Integer age, String text, Map<String, String> ihc,
                          List<String> genes, List<String> cnvs, List<String> fusions, Double tmb, String msi,
                          List<String> signatures, List<String> allowedSites) { }

    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record ModelOutput(Map<String, Double> probabilities, Double weight) { }

    /** probabilities = the combined distribution; site_set = 90% set (optional; computed if absent). */
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    record PredictResponse(String modelVersion, Map<String, Double> probabilities, ModelOutput model1, ModelOutput model2,
                           List<String> siteSet, Boolean demo, Long latencyMs) { }
}
