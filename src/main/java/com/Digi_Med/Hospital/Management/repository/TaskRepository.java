package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Task;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface TaskRepository extends JpaRepository<Task, Long> {
    @Query("select t from Task t left join fetch t.patient where t.owner.id = :ownerId and t.done = false order by t.dueDate nulls last, t.id")
    List<Task> findOpenForOwner(Long ownerId);
}
