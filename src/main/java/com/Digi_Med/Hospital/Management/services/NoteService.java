package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.models.Note;
import com.Digi_Med.Hospital.Management.models.Patient;
import com.Digi_Med.Hospital.Management.models.User;

/** Notes: drafts autosave, signing makes them immutable. */
public interface NoteService {

    RecordDtos.NoteView create(Long patientId, RecordDtos.NoteRequest request);

    /** Autosave of a draft (author only, every ~10 s from the editor). */
    RecordDtos.NoteView updateDraft(Long noteId, RecordDtos.DraftUpdate request);

    RecordDtos.NoteView sign(Long noteId);

    /** Ask Utsho "Add to note as draft": an unsigned draft labelled "Drafted with Ask Utsho". */
    RecordDtos.NoteView createAssistantDraft(Long patientId, RecordDtos.AssistantDraftRequest request);

    /** Used by other services (CUP decision, tumour board outcome) to write a signed entry in the record. */
    Note writeSigned(Patient patient, User author, Note.Type type, Note.Origin origin, String title, String text);

    /** Used by Ask Utsho features that draft text for the doctor to review. */
    Note writeDraft(Patient patient, User author, Note.Type type, String title, String text);
}
