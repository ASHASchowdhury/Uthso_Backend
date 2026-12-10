package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "imaging_reports")
@Getter
@Setter
@NoArgsConstructor
public class ImagingReport extends ResultRecord {

    public enum Modality { PET_CT, CT, MRI, ULTRASOUND, XRAY, MAMMOGRAPHY, OTHER }

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Modality modality;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(length = 20000)
    private String reportText;

    @Column(length = 5000)
    private String impression;

    @Column(length = 160)
    private String authorName;

    @Column(nullable = false)
    private boolean outsideReport;
}
