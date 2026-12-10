package com.Digi_Med.Hospital.Management.models;

import com.Digi_Med.Hospital.Management.util.StringListConverter;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "ngs_reports")
@Getter
@Setter
@NoArgsConstructor
public class NgsReport extends ResultRecord {

    @Column(length = 200)
    private String labName;

    /** Variants as reported, e.g. "KRAS G12D", "APC". */
    @Convert(converter = StringListConverter.class)
    @Column(length = 2000)
    private List<String> genes = new ArrayList<>();

    /** e.g. "ERBB2 amp", "CDKN2A del". */
    @Convert(converter = StringListConverter.class)
    @Column(length = 1000)
    private List<String> cnvs = new ArrayList<>();

    /** e.g. "ALK fusion", "TMPRSS2-ERG". */
    @Convert(converter = StringListConverter.class)
    @Column(length = 1000)
    private List<String> fusions = new ArrayList<>();

    /** mut/Mb, 0-500. */
    private Double tmb;

    @Enumerated(EnumType.STRING)
    @Column(length = 10)
    private MsiStatus msi;

    /** Null = not in report. */
    @Convert(converter = StringListConverter.class)
    @Column(length = 1000)
    private List<String> signatures;

    private Long documentId;
}
