package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "tumour_board_meetings")
@Getter
@Setter
@NoArgsConstructor
public class TumourBoardMeeting extends BaseEntity {

    public enum Status { SCHEDULED, IN_PROGRESS, CLOSED }

    @Column(nullable = false)
    private Instant startsAt;

    @Column(nullable = false)
    private Instant endsAt;

    @Column(length = 200)
    private String room;

    @Column(length = 500)
    private String videoLink;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "chair_id", nullable = false)
    private User chair;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Status status = Status.SCHEDULED;

    @OneToMany(mappedBy = "meeting", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<BoardAttendee> attendees = new ArrayList<>();
}
