package com.Digi_Med.Hospital.Management.models;

/** One ranked site with its calibrated probability (0..1). Stored as JSON inside CupPrediction. */
public record SitePrediction(CancerSite site, double probability) {
}
