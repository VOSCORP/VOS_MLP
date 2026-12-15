package com.voscorp.vosmlp.voting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VotingOptionRepository extends JpaRepository<VotingOption, Long> {
    List<VotingOption> findByVoting(Voting voting);
}