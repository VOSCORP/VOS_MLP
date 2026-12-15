package com.voscorp.vosmlp.decree;

public enum DecreeStatus {
    OPEN("Ждёт переголосования", "warn"),
    FULFILLED("Выполнен", "ok"),
    OVERDUE("Просрочен", "bad");

    private final String label;
    private final String css;

    DecreeStatus(String label, String css) {
        this.label = label;
        this.css = css;
    }

    public String getLabel() { return label; }
    public String getCss() { return css; }
}