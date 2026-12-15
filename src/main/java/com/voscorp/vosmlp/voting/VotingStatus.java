package com.voscorp.vosmlp.voting;

public enum VotingStatus {
    OPEN("Идёт голосование", "warn"),
    CLOSED("Голосование завершено", "ok"),
    DECIDED("Решение принято", "ok"),
    CANCELLED("Отменено", "bad");

    private final String label;
    private final String css;

    VotingStatus(String label, String css) {
        this.label = label;
        this.css = css;
    }

    public String getLabel() { return label; }
    public String getCss() { return css; }
}