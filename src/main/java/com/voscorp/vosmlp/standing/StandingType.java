package com.voscorp.vosmlp.standing;

public enum StandingType {
    DISCIPLINARY("Дисциплинарное", 25, "bad"),
    REMARK("Замечание", 10, "warn"),
    NOTE("Примечание", 3, "ok");

    private final String label;
    private final int points; // сколько баллов снимается
    private final String css;

    StandingType(String label, int points, String css) {
        this.label = label;
        this.points = points;
        this.css = css;
    }

    public String getLabel() { return label; }
    public int getPoints() { return points; }
    public String getCss() { return css; }
}