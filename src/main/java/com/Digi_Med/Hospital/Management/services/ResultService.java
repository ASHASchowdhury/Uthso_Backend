package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;

public interface ResultService {

    /** One click: records who acknowledged and when. Undoable for 10 s by the same doctor. */
    RecordDtos.LabView acknowledge(Long labResultId);

    RecordDtos.LabView undoAcknowledge(Long labResultId);

    /** kind: lab, pathology, imaging, ngs. Signing records that the doctor reviewed the result. */
    void sign(String kind, Long resultId);

    RecordDtos.CreatedRef addLab(Long patientId, RecordDtos.LabResultRequest request);

    RecordDtos.CreatedRef addImaging(Long patientId, RecordDtos.ImagingRequest request);

    RecordDtos.CreatedRef addPathology(Long patientId, RecordDtos.PathologyRequest request);

    /** Also notifies the lead doctor and offers a Stage 2 re-run when a Stage 1 CUP result exists. */
    RecordDtos.CreatedRef addNgs(Long patientId, RecordDtos.NgsRequest request);
}
