package com.Digi_Med.Hospital.Management.services;

import com.Digi_Med.Hospital.Management.dtos.TodayDtos;

public interface TodayService {

    /** The signed-in doctor's day: urgent items first, then clinic, results to review, tasks and the next tumour board. */
    TodayDtos.Today today();
}
