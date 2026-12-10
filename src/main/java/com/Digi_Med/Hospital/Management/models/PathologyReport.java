package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "pathology_reports")
@Getter
@Setter
@NoArgsConstructor
public class PathologyReport extends ResultRecord {

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 200)
    private String specimen;

    @Column(length = 5000)
    private String diagnosisText;

    @Column(length = 20000)
    private String reportText;

    @Column(length = 160)
    private String pathologistName;

    @OneToMany(mappedBy = "report", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<IhcResult> ihcResults = new ArrayList<>();

    public void addIhc(String marker, IhcStatus result) {
        IhcResult r = new IhcResult();
        r.setReport(this);
        r.setMarker(marker);
        r.setResult(result);
        ihcResults.add(r);
    }
}
