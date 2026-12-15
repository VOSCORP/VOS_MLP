package com.voscorp.vosmlp.auth;

import com.voscorp.vosmlp.students.Student;
import jakarta.persistence.*;

@Entity
@Table(name = "app_user")
public class AppUser {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private String username;

    private String passwordHash;
    private String fullName;
    private java.time.LocalDateTime votingBannedUntil;     // нельзя голосовать и быть кандидатом
    private java.time.LocalDateTime candidacyBannedUntil;  // нельзя быть старостой (дисквалификация)

    @Enumerated(EnumType.STRING)
    @Column(name = "user_role")
    private UserRole role;

    protected AppUser() {}

    public AppUser(String username, String passwordHash, String fullName, UserRole role) {
        this.username = username;
        this.passwordHash = passwordHash;
        this.fullName = fullName;
        this.role = role;
    }

    public Long getId() { return id; }
    public String getUsername() { return username; }
    public String getPasswordHash() { return passwordHash; }
    public String getFullName() { return fullName; }
    public UserRole getRole() { return role; }

    // для студента и старосты это он сам, для родителя это его ребёнок
    @ManyToOne
    private Student linkedStudent;

    public Student getLinkedStudent() { return linkedStudent; }
    public void setLinkedStudent(Student linkedStudent) { this.linkedStudent = linkedStudent; }

    public java.time.LocalDateTime getVotingBannedUntil() { return votingBannedUntil; }
    public void setVotingBannedUntil(java.time.LocalDateTime value) { this.votingBannedUntil = value; }
    public java.time.LocalDateTime getCandidacyBannedUntil() { return candidacyBannedUntil; }
    public void setCandidacyBannedUntil(java.time.LocalDateTime value) { this.candidacyBannedUntil = value; }

    public boolean isVotingBanned() {
        return votingBannedUntil != null && votingBannedUntil.isAfter(java.time.LocalDateTime.now());
    }

    public boolean isCandidacyBanned() {
        return candidacyBannedUntil != null && candidacyBannedUntil.isAfter(java.time.LocalDateTime.now());
    }

    public void setRole(UserRole role) { this.role = role; }
}