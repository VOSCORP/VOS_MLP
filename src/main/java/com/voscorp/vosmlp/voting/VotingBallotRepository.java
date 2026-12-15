package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VotingBallotRepository extends JpaRepository<VotingBallot, Long> {
    List<VotingBallot> findByVoting(Voting voting);
    boolean existsByVotingAndVoter(Voting voting, AppUser voter);
}