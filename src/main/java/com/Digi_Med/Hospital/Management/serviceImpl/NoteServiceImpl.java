package com.Digi_Med.Hospital.Management.serviceImpl;

import com.Digi_Med.Hospital.Management.dtos.RecordDtos;
import com.Digi_Med.Hospital.Management.exception.BusinessRuleException;
import com.Digi_Med.Hospital.Management.exception.ConflictException;
import com.Digi_Med.Hospital.Management.exception.ForbiddenOperationException;
import com.Digi_Med.Hospital.Management.exception.NotFoundException;
import com.Digi_Med.Hospital.Management.models.*;
import com.Digi_Med.Hospital.Management.repository.DoctorRepository;
import com.Digi_Med.Hospital.Management.repository.NoteRepository;
import com.Digi_Med.Hospital.Management.repository.PatientRepository;
import com.Digi_Med.Hospital.Management.repository.UserRepository;
import com.Digi_Med.Hospital.Management.security.CurrentUser;
import com.Digi_Med.Hospital.Management.services.AuditService;
import com.Digi_Med.Hospital.Management.services.NoteService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

@Service
@RequiredArgsConstructor
public class NoteServiceImpl implements NoteService {

    static final String ASSISTANT_DRAFT_TITLE = "Drafted with Ask Utsho";

    private final NoteRepository notes;
    private final PatientRepository patients;
    private final UserRepository users;
    private final DoctorRepository doctors;
    private final CurrentUser currentUser;
    private final AuditService audit;
    private final Clock clock;

    @Override
    @Transactional
    public RecordDtos.NoteView create(Long patientId, RecordDtos.NoteRequest r) {
        Patient patient = patient(patientId);
        User author = users.getReferenceById(currentUser.id());
        Note.Type type = r.type() == null ? defaultType(author) : r.type();
        if (type == Note.Type.BOARD_OUTCOME || type == Note.Type.CUP_DECISION) {
            throw new BusinessRuleException("SYSTEM_NOTE_TYPE", "That note type is written by the tumour board or CUP decision.", "type");
        }
        Note n = build(patient, author, type, Note.Origin.MANUAL, r.title(), r.text());
        if (r.sign()) {
            n.setStatus(Note.Status.SIGNED);
            n.setSignedAt(clock.instant());
        }
        notes.save(n);
        audit.record(r.sign() ? "SIGN" : "CREATE", "Note", n.getId(), patientId, n.getType().name());
        return RecordMapper.note(n);
    }

    @Override
    @Transactional
    public RecordDtos.NoteView updateDraft(Long noteId, RecordDtos.DraftUpdate r) {
        Note n = ownDraft(noteId);
        n.setTitle(r.title());
        n.setText(r.text());
        audit.record("UPDATE", "Note", n.getId(), n.getPatient().getId(), "draft autosave");
        return RecordMapper.note(n);
    }

    @Override
    @Transactional
    public RecordDtos.NoteView sign(Long noteId) {
        Note n = ownDraft(noteId);
        n.setStatus(Note.Status.SIGNED);
        n.setSignedAt(clock.instant());
        audit.record("SIGN", "Note", n.getId(), n.getPatient().getId(), n.getOrigin().name());
        return RecordMapper.note(n);
    }

    @Override
    @Transactional
    public RecordDtos.NoteView createAssistantDraft(Long patientId, RecordDtos.AssistantDraftRequest r) {
        if (!"ask-utsho".equalsIgnoreCase(r.origin())) {
            throw new BusinessRuleException("VALIDATION_FAILED", "origin must be \"ask-utsho\"", "origin");
        }
        Note n = writeDraft(patient(patientId), users.getReferenceById(currentUser.id()), Note.Type.CLINIC_NOTE,
                ASSISTANT_DRAFT_TITLE, r.text());
        return RecordMapper.note(n);
    }

    @Override
    @Transactional
    public Note writeSigned(Patient patient, User author, Note.Type type, Note.Origin origin, String title, String text) {
        Note n = build(patient, author, type, origin, title, text);
        n.setStatus(Note.Status.SIGNED);
        n.setSignedAt(clock.instant());
        notes.save(n);
        audit.record("SIGN", "Note", n.getId(), patient.getId(), type.name());
        return n;
    }

    @Override
    @Transactional
    public Note writeDraft(Patient patient, User author, Note.Type type, String title, String text) {
        Note n = build(patient, author, type, Note.Origin.ASK_UTSHO, title, text);
        notes.save(n);
        audit.record("CREATE", "Note", n.getId(), patient.getId(), "draft, origin=ASK_UTSHO");
        return n;
    }

    private Note build(Patient patient, User author, Note.Type type, Note.Origin origin, String title, String text) {
        Note n = new Note();
        n.setPatient(patient);
        n.setAuthor(author);
        n.setAuthorSpecialty(doctors.findByUserId(author.getId()).map(Doctor::getSpecialization)
                .orElse(author.getRole() == Role.NURSE ? "Nursing" : null));
        n.setType(type);
        n.setOrigin(origin);
        n.setTitle(title);
        n.setText(text);
        n.setStatus(Note.Status.DRAFT);
        return n;
    }

    private Note ownDraft(Long noteId) {
        Note n = notes.findById(noteId).orElseThrow(() -> new NotFoundException("Note", noteId));
        if (!n.getAuthor().getId().equals(currentUser.id())) {
            throw new ForbiddenOperationException("Only the author can edit or sign this note.");
        }
        if (n.getStatus() != Note.Status.DRAFT) {
            throw new ConflictException("NOTE_SIGNED", "This note is signed and cannot be changed. Mark it entered in error instead.");
        }
        return n;
    }

    private static Note.Type defaultType(User author) {
        return author.getRole() == Role.NURSE ? Note.Type.NURSING_NOTE : Note.Type.CLINIC_NOTE;
    }

    private Patient patient(Long id) {
        return patients.findById(id).orElseThrow(() -> new NotFoundException("Patient", id));
    }
}
