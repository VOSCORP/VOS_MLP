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

    @Enumerated(EnumType.STRING)
    @Column(name = "consent_status")
    private ConsentStatus consent;

    protected VotingOption() {}

    public VotingOption(Voting voting, AppUser candidate) {
        this.voting = voting;
        this.candidate = candidate;
        this.consent = ConsentStatus.NOT_ASKED;
    }

    public Long getId() { return id; }
    public Voting getVoting() { return voting; }
    public AppUser getCandidate() { return candidate; }
    public ConsentStatus getConsent() { return consent; }
    public void setConsent(ConsentStatus consent) { this.consent = consent; }
}