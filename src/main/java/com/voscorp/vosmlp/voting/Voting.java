package com.voscorp.vosmlp.voting;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.journal.StudyGroup;
import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
public class Voting {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "voting_type")
    private VotingType type;

    @ManyToOne
    private StudyGroup studyGroup;

    @ManyToOne
    private AppUser createdBy;

    @Enumerated(EnumType.STRING)
    @Column(name = "voting_status")
    private VotingStatus status;

    private LocalDateTime createdAt;
    private LocalDateTime closesAt;
    private LocalDateTime closedAt;

    @Column(length = 300)
    private String decision;      // итог, например «Назначен староста: …»
    private LocalDateTime decidedAt;

    protected Voting() {}

    public Voting(VotingType type, StudyGroup studyGroup, AppUser createdBy, LocalDateTime closesAt) {
        this.type = type;
        this.studyGroup = studyGroup;
        this.createdBy = createdBy;
        this.closesAt = closesAt;
        this.status = VotingStatus.OPEN;
        this.createdAt = LocalDateTime.now();
    }

    public void close() {
        this.status = VotingStatus.CLOSED;
        this.closedAt = LocalDateTime.now();
    }

    public void markDecided(String text) {
        this.status = VotingStatus.DECIDED;
        this.decision = text;
        this.decidedAt = LocalDateTime.now();
    }

    public boolean isOpen() { return status == VotingStatus.OPEN; }

    public Long getId() { return id; }
    public VotingType getType() { return type; }
    public StudyGroup getStudyGroup() { return studyGroup; }
    public AppUser getCreatedBy() { return createdBy; }
    public VotingStatus getStatus() { return status; }
    public void setStatus(VotingStatus status) { this.status = status; }
    public LocalDateTime getCreatedAt() { return createdAt; }
    public LocalDateTime getClosesAt() { return closesAt; }
    public LocalDateTime getClosedAt() { return closedAt; }
    public String getDecision() { return decision; }
    public LocalDateTime getDecidedAt() { return decidedAt; }
}