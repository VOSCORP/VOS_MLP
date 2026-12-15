package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import jakarta.persistence.*;

// Один пункт голосования: кандидат (или староста при голосовании о снятии)
@Entity
public class VotingOption {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private Voting voting;

    @ManyToOne
    private AppUser candidate;

    protected VotingOption() {}

    public VotingOption(Voting voting, AppUser candidate) {
        this.voting = voting;
        this.candidate = candidate;
    }

    public Long getId() { return id; }
    public Voting getVoting() { return voting; }
    public AppUser getCandidate() { return candidate; }
}