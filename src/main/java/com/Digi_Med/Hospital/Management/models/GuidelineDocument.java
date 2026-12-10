package com.Digi_Med.Hospital.Management.models;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/** Approved guideline library used by Ask Utsho. Only approved documents are retrieved. */
@Entity
@Table(name = "guideline_documents")
@Getter
@Setter
@NoArgsConstructor
public class GuidelineDocument extends BaseEntity {

    @Column(nullable = false, unique = true, length = 60)
    private String code;

    @Column(nullable = false, length = 300)
    private String title;

    @Column(length = 40)
    private String docVersion;

    @Column(nullable = false, length = 50000)
    private String content;

    @Column(nullable = false)
    private boolean approved;

    @Column(length = 160)
    private String approvedBy;

    private Instant approvedAt;
}
