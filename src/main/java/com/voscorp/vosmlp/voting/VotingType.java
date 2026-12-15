package com.voscorp.vosmlp.voting;

import java.util.List;

public enum VotingType {
    STAROSTA_APPOINTMENT("Назначение старосты", true),
    STAROSTA_REVOTE("Переголосование старосты", true),
    STAROSTA_REMOVAL("Снятие старосты с поста", false);

    private final String label;
    private final boolean candidateBased; // false: единственный пункт, текущий староста

    VotingType(String label, boolean candidateBased) {
        this.label = label;
        this.candidateBased = candidateBased;
    }

    public String getLabel() { return label; }
    public boolean isCandidateBased() { return candidateBased; }

    public static List<VotingType> forCurator() { return List.of(values()); }
}