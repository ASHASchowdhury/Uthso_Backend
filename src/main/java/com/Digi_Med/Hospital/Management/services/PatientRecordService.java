package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;

import java.util.List;

/** Patient record screen: summary, tabs, and clinical entries made from the record. */
public interface PatientRecordService {

    /** Writes a VIEW audit entry. Roles without clinical access get identity and contact only. */
    RecordDtos.Summary summary(Long patientId);

    RecordDtos.ResultsTab results(Long patientId);

    RecordDtos.LabTrend labTrend(Long patientId, String testName);

    List<RecordDtos.ImagingView> imaging(Long patientId);

    List<RecordDtos.PathologyView> pathology(Long patientId);

    List<RecordDtos.NgsView> ngs(Long patientId);

    RecordDtos.TreatmentTab treatment(Long patientId);

    List<RecordDtos.NoteView> notes(Long patientId);

    List<RecordDtos.VitalsView> vitals(Long patientId);

    RecordDtos.VitalsView recordVitals(Long patientId, RecordDtos.VitalsRequest request);

    RecordDtos.OrderView placeOrder(Long patientId, RecordDtos.OrderRequest request);

    RecordDtos.ProblemView addProblem(Long patientId, RecordDtos.ProblemRequest request);

    RecordDtos.MedicationView addMedication(Long patientId, RecordDtos.MedicationRequest request);

    void stopMedication(Long medicationId);
}
