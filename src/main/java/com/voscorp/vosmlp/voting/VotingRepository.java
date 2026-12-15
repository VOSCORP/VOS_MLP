package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.journal.StudyGroup;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VotingRepository extends JpaRepository<Voting, Long> {
    List<Voting> findAllByOrderByCreatedAtDesc();
    List<Voting> findByStudyGroupOrderByCreatedAtDesc(StudyGroup studyGroup);
    List<Voting> findByCreatedByOrderByCreatedAtDesc(AppUser createdBy);
    List<Voting> findByStatus(VotingStatus status);
    boolean existsByStudyGroupAndStatus(StudyGroup studyGroup, VotingStatus status);
}