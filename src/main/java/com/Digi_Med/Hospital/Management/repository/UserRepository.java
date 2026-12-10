package com.Digi_Med.Hospital.Management.repository;

import com.Digi_Med.Hospital.Management.models.Role;
import com.Digi_Med.Hospital.Management.models.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByEmailIgnoreCase(String email);

    boolean existsByEmailIgnoreCase(String email);

    List<User> findByRoleAndEnabledTrueOrderByFullName(Role role);

    @Query("select u.enabled from User u where u.id = :id")
    Optional<Boolean> isEnabled(Long id);
}
