package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.TumourBoardMeeting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface TumourBoardMeetingRepository extends JpaRepository<TumourBoardMeeting, Long> {
    Optional<TumourBoardMeeting> findFirstByEndsAtAfterAndStatusNotOrderByStartsAtAsc(Instant after, TumourBoardMeeting.Status status);

    Optional<TumourBoardMeeting> findFirstByStartsAtAfterOrderByStartsAtAsc(Instant after);

    List<TumourBoardMeeting> findByStartsAtBetweenOrderByStartsAt(Instant from, Instant to);
}
