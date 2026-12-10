package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "board_actions")
@Getter
@Setter
@NoArgsConstructor
public class BoardAction extends BaseEntity {

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "board_case_id", nullable = false)
    private BoardCase boardCase;

    @Column(nullable = false, length = 500)
    private String task;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id", nullable = false)
    private User owner;

    private LocalDate dueDate;

    private Long taskId;
}
