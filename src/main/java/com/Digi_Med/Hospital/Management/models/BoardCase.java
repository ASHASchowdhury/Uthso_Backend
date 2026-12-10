package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "board_cases")
@Getter
@Setter
@NoArgsConstructor
public class BoardCase extends BaseEntity {

    public enum Status { UPCOMING, NOW, DECIDED }

    public enum Plan {
        FURTHER_WORKUP("Further work-up, re-discuss"), START_TREATMENT("Start treatment"),
        BEST_SUPPORTIVE_CARE("Best supportive care");
        private final String label;
        Plan(String label) { this.label = label; }
        public String label() { return label; }
    }

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "meeting_id", nullable = false)
    private TumourBoardMeeting meeting;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "patient_id", nullable = false)
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cup_case_id")
    private CupCase cupCase;

    private Instant slotAt;

    @Column(nullable = false)
    private int orderIndex;

    @Column(nullable = false, length = 1000)
    private String question;

    /** Short agenda tag, e.g. "CUP · models disagree". */
    @Column(length = 200)
    private String agendaTag;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "presented_by_id")
    private User presentedBy;

    @Column(length = 5000)
    private String keyFindings;

    /** Read-only JSON copy of the CUP result (model version, stage, sites). */
    @Column(length = 10000)
    private String aiSummary;

    @Column(length = 20000)
    private String notes;

    private Long notesUpdatedById;

    private Instant notesUpdatedAt;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private CancerSite consensusSite;

    @Column(length = 200)
    private String consensusOther;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private Plan plan;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.UPCOMING;

    private Long outcomeById;

    private Instant outcomeAt;

    private Long outcomeDecisionId;

    private Long outcomeNoteId;

    private Long carriedFromId;

    @OneToMany(mappedBy = "boardCase", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<BoardAction> actions = new ArrayList<>();

    @Version
    @Column(nullable = false)
    private Long version;
}
