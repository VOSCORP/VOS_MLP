package com.voscorp.vosmlp.voting;

import jakarta.persistence.*;

// Выбор «За» или «Против» по одному пункту. «Воздержался» не записывается вообще.
@Entity
public class VoteChoice {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private VotingBallot ballot;

    @ManyToOne
    private VotingOption option;

    @Enumerated(EnumType.STRING)
    @Column(name = "vote_choice")
    private VoteValue choice;

    protected VoteChoice() {}

    public VoteChoice(VotingBallot ballot, VotingOption option, VoteValue choice) {
        this.ballot = ballot;
        this.option = option;
        this.choice = choice;
    }

    public Long getId() { return id; }
    public VotingBallot getBallot() { return ballot; }
    public VotingOption getOption() { return option; }
    public VoteValue getChoice() { return choice; }
}