package com.voscorp.vosmlp.standing;

import com.voscorp.vosmlp.auth.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface StandingRecordRepository extends JpaRepository<StandingRecord, Long> {
    List<StandingRecord> findBySubjectOrderByCreatedAtDesc(AppUser subject);
}