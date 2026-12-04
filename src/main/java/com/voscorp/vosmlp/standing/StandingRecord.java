package com.voscorp.vosmlp.standing;

import com.voscorp.vosmlp.auth.AppUser;
import jakarta.persistence.*;

import java.time.LocalDateTime;

// Запись в «Положении» (замечание, примечание). Дисциплинарные уведомления студентов берутся из своей таблицы.
@Entity
public class StandingRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    private AppUser subject;

    @Enumerated(EnumType.STRING)
    @Column(name = "standing_type")
    private StandingType type;

    @Column(length = 500)
    private String reason;

    private String source;
    private LocalDateTime createdAt;

    protected StandingRecord() {}

    public StandingRecord(AppUser subject, StandingType type, String reason, String source) {
        this(subject, type, reason, source, LocalDateTime.now());
    }

    public StandingRecord(AppUser subject, StandingType type, String reason, String source, LocalDateTime createdAt) {
        this.subject = subject;
        this.type = type;
        this.reason = reason;
        this.source = source;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public AppUser getSubject() { return subject; }
    public StandingType getType() { return type; }
    public String getReason() { return reason; }
    public String getSource() { return source; }
    public LocalDateTime getCreatedAt() { return createdAt; }
}