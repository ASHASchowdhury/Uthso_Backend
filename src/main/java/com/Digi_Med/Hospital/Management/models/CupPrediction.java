package com.Digi_Med.Hospital.Management.models;

import com.Digi_Med.Hospital.Management.util.SitePredictionListConverter;
import com.Digi_Med.Hospital.Management.util.StringListConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/** One model run. Immutable: the exact inputs sent are stored so the result can be reproduced. */
@Entity
@Immutable
@Table(name = "cup_predictions")
@Getter
@Setter
@NoArgsConstructor
public class CupPrediction {

    public enum Agreement { AGREE, DISAGREE, MODEL1_ONLY }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "case_id", nullable = false)
    private CupCase cupCase;

    /** 1 = Day 0 without NGS, 2 = with NGS. */
    @Column(nullable = false)
    private int stage;

    @Column(nullable = false, length = 40)
    private String modelVersion;

    @Column(nullable = false)
    private int inputVersion;

    /** Exact (masked) request sent to the inference service, JSON. */
    @Column(nullable = false, length = 100000)
    private String inputsSnapshot;

    @Column(nullable = false, length = 64)
    private String inputsHash;

    @Convert(converter = SitePredictionListConverter.class)
    @Column(name = "top3", nullable = false, length = 2000)
    private List<SitePrediction> top3 = new ArrayList<>();

    /** 90% site set; empty = refer to tumour board. Stored as site enum names. */
    @Convert(converter = StringListConverter.class)
    @Column(nullable = false, length = 500)
    private List<String> siteSet = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    @Column(name = "model1_site", length = 30)
    private CancerSite model1Site;

    @Column(name = "model1_probability")
    private Double model1Probability;

    @Column(name = "model1_weight", nullable = false)
    private double model1Weight;

    @Column(name = "model2_ran", nullable = false)
    private boolean model2Ran;

    @Enumerated(EnumType.STRING)
    @Column(name = "model2_site", length = 30)
    private CancerSite model2Site;

    @Column(name = "model2_probability")
    private Double model2Probability;

    @Column(name = "model2_weight", nullable = false)
    private double model2Weight;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Agreement agreement;

    @Column(nullable = false)
    private boolean lowConfidence;

    /** The exact masked text Model 1 read. */
    @Column(length = 50000)
    private String maskedText;

    /** Model not clinically validated: show "demo data". */
    @Column(nullable = false)
    private boolean demo;

    private Long latencyMs;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "run_by_id", nullable = false)
    private User runBy;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    public SitePrediction top() {
        return top3.isEmpty() ? null : top3.get(0);
    }
}
