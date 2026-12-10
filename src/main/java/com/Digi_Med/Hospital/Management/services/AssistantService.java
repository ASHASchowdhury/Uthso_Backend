package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.AssistantDtos;

/** Ask Utsho. Answers come only from the patient's own record and approved guidelines, with citations. */
public interface AssistantService {

    /** Deterministic pre-visit brief built from the record (no language model). */
    AssistantDtos.Brief brief(Long patientId);

    /** Retrieval + on-premises language model. Identifiers are replaced by tokens before the call. */
    AssistantDtos.Answer ask(Long patientId, String question);

    /** Rule-based symptom triage from the approved symptom rules. Suggestions, not a diagnosis. */
    AssistantDtos.SymptomResult symptomCheck(Long patientId, String symptoms);

    /** Writes the brief as an unsigned draft note for the doctor to edit and sign. */
    AssistantDtos.DraftNoteResult draftNote(Long patientId);
}
