package com.Digi_Med.Hospital.Management.models;

import com.Digi_Med.Hospital.Management.util.SitePredictionListConverter;
import com.Digi_Med.Hospital.Management.util.StringListConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * A signed CUP decision. Cannot be edited after signing; only superseded by a new signed
 * decision with a reason. The active decision is the one no other decision supersedes.
 */
@Entity
@Immutable
@Table(name = "review_decisions")
@Getter
@Setter
@NoArgsConstructor
public class ReviewDecision {

    public enum Choice { AGREE, DIFFERENT, BOARD, BOARD_CONSENSUS }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "case_id", nullable = false)
    private CupCase cupCase;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "prediction_id")
    private CupPrediction prediction;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Choice choice;

    /** Chosen primary; null when sent to the board undecided. */
    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private CancerSite site;

    @Column(length = 500)
    private String nextStep;

    private Integer stage;

    @Column(length = 40)
    private String modelVersion;

    @Convert(converter = SitePredictionListConverter.class)
    @Column(name = "ai_top3", length = 2000)
    private List<SitePrediction> aiTop3 = new ArrayList<>();

    @Convert(converter = StringListConverter.class)
    @Column(length = 500)
    private List<String> siteSet = new ArrayList<>();

    /** The confirmed input snapshot the AI used. */
    @Column(length = 100000)
    private String inputsSnapshot;

    @Column(length = 64)
    private String inputsHash;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "signed_by_id", nullable = false)
    private User signedBy;

    @Column(nullable = false)
    private Instant signedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "supersedes_id")
    private ReviewDecision supersedes;

    @Column(length = 1000)
    private String reason;

    private Long boardCaseId;
}
