package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.BoardDtos;

import java.time.LocalDate;
import java.util.List;

public interface TumourBoardService {

    List<BoardDtos.MeetingSummary> meetings(LocalDate from, LocalDate to);

    /** The next meeting that has not closed, or 404. */
    BoardDtos.MeetingView next();

    BoardDtos.MeetingView meeting(Long meetingId);

    BoardDtos.MeetingView createMeeting(BoardDtos.MeetingRequest request);

    BoardDtos.CaseView addCase(Long meetingId, BoardDtos.AddCaseRequest request);

    BoardDtos.CaseView updateNotes(Long boardCaseId, BoardDtos.NotesRequest request);

    BoardDtos.MeetingView start(Long meetingId);

    /** Chair only: consensus, plan and actions; writes tasks, a signed note and (for CUP) a superseding board decision. */
    BoardDtos.OutcomeResult recordOutcome(Long boardCaseId, BoardDtos.OutcomeRequest request);

    BoardDtos.MeetingView close(Long meetingId);
}
