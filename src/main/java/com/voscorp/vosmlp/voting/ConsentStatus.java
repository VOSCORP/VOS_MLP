package com.voscorp.vosmlp.voting;

public enum ConsentStatus {
    NOT_ASKED("Согласие не запрашивалось", "warn"),
    PENDING("Ждём ответа", "warn"),
    AGREED("Согласен", "ok"),
    DECLINED("Отказался", "bad"),
    REMOVED("Убран из голосования", "bad");

    private final String label;
    private final String css;

    ConsentStatus(String label, String css) {
        this.label = label;
        this.css = css;
    }

    public String getLabel() { return label; }
    public String getCss() { return css; }
}