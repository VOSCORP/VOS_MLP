package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import jakarta.persistence.*;

import java.time.LocalDateTime;

// Отправленный бюллетень: один на голосующего, изменить нельзя
@Entity
public class VotingBallot {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private Voting voting;

    @ManyToOne
    private AppUser voter;

    private LocalDateTime submittedAt;

    protected VotingBallot() {}

    public VotingBallot(Voting voting, AppUser voter) {
        this.voting = voting;
        this.voter = voter;
        this.submittedAt = LocalDateTime.now();
    }

    public Long getId() { return id; }
    public Voting getVoting() { return voting; }
    public AppUser getVoter() { return voter; }
}