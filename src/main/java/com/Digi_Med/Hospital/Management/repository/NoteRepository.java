package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Note;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface NoteRepository extends JpaRepository<Note, Long> {

    @Query("select n from Note n join fetch n.author where n.patient.id = :patientId order by coalesce(n.signedAt, n.createdAt) desc")
    List<Note> findForPatient(Long patientId);

    @Query("""
            select n from Note n join fetch n.author where n.patient.id = :patientId and n.status = 'SIGNED'
              and n.enteredInError = false order by n.signedAt desc""")
    List<Note> findSignedForPatient(Long patientId);
}
