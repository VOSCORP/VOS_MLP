package com.voscorp.vosmlp.voting;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface VoteChoiceRepository extends JpaRepository<VoteChoice, Long> {
    List<VoteChoice> findByBallotVoting(Voting voting);
}