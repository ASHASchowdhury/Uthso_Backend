package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.ScheduleBlock;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.time.Instant;
import java.util.List;

public interface ScheduleBlockRepository extends JpaRepository<ScheduleBlock, Long> {

    @Query("""
            select b from ScheduleBlock b where b.doctor.id = :doctorId
              and b.startAt < :to and b.endAt > :from order by b.startAt""")
    List<ScheduleBlock> findForDoctorBetween(Long doctorId, Instant from, Instant to);
}
