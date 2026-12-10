package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.BoardCase;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface BoardCaseRepository extends JpaRepository<BoardCase, Long> {

    @Query("select c from BoardCase c join fetch c.patient p join fetch p.leadDoctor where c.meeting.id = :meetingId order by c.orderIndex")
    List<BoardCase> findForMeeting(Long meetingId);

    @Query("select c from BoardCase c join fetch c.meeting m where c.patient.id = :patientId order by m.startsAt desc")
    List<BoardCase> findForPatient(Long patientId);

    long countByMeetingId(Long meetingId);
}
