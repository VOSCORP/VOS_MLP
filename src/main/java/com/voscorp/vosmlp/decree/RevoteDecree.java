package com.voscorp.vosmlp.decree;

import com.voscorp.vosmlp.auth.AppUser;
import com.voscorp.vosmlp.journal.StudyGroup;
import jakarta.persistence.*;

import java.time.LocalDateTime;

// Указ администрации куратору: провести переголосование старосты в срок
@Entity
public class RevoteDecree {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private StudyGroup studyGroup;

    @ManyToOne
    private AppUser curator;

    @ManyToOne
    private AppUser issuedBy;

    private String removedName;
    private long noticeCount;
    private LocalDateTime issuedAt;
    private LocalDateTime deadline;

    @Enumerated(EnumType.STRING)
    @Column(name = "decree_status")
    private DecreeStatus status;

    private Long votingId;
    private LocalDateTime fulfilledAt;

    protected RevoteDecree() {}

    public RevoteDecree(StudyGroup studyGroup, AppUser curator, AppUser issuedBy, String removedName,
                        long noticeCount, LocalDateTime deadline) {
        this.studyGroup = studyGroup;
        this.curator = curator;
        this.issuedBy = issuedBy;
        this.removedName = removedName;
        this.noticeCount = noticeCount;
        this.deadline = deadline;
        this.issuedAt = LocalDateTime.now();
        this.status = DecreeStatus.OPEN;
    }

    public void fulfill(Long votingId) {
        this.status = DecreeStatus.FULFILLED;
        this.votingId = votingId;
        this.fulfilledAt = LocalDateTime.now();
    }

    public void markOverdue() { this.status = DecreeStatus.OVERDUE; }

    public Long getId() { return id; }
    public StudyGroup getStudyGroup() { return studyGroup; }
    public AppUser getCurator() { return curator; }
    public AppUser getIssuedBy() { return issuedBy; }
    public String getRemovedName() { return removedName; }
    public long getNoticeCount() { return noticeCount; }
    public LocalDateTime getIssuedAt() { return issuedAt; }
    public LocalDateTime getDeadline() { return deadline; }
    public DecreeStatus getStatus() { return status; }
    public Long getVotingId() { return votingId; }
}