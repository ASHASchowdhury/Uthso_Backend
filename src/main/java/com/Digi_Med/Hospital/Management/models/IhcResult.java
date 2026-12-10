package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "ihc_results", uniqueConstraints = @UniqueConstraint(columnNames = {"pathology_report_id", "marker"}))
@Getter
@Setter
@NoArgsConstructor
public class IhcResult {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @JoinColumn(name = "pathology_report_id", nullable = false)
    private PathologyReport report;

    @Column(nullable = false, length = 30)
    private String marker;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 15)
    private IhcStatus result = IhcStatus.NOT_TESTED;
}
