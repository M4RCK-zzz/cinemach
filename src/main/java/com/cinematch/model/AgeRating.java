package com.cinematch.model;

/** Clasificación por edad del contenido. */
public enum AgeRating {
    ATP(0, "ATP"),
    MAS7(7, "+7"),
    MAS13(13, "+13"),
    MAS16(16, "+16"),
    MAS18(18, "+18");

    private final int minAge;
    private final String label;

    AgeRating(int minAge, String label) {
        this.minAge = minAge;
        this.label = label;
    }

    public int minAge() {
        return minAge;
    }

    public String label() {
        return label;
    }

    public static AgeRating fromLabel(String label) {
        if (label != null) {
            String l = label.trim();
            for (AgeRating r : values()) {
                if (r.label.equalsIgnoreCase(l) || r.name().equalsIgnoreCase(l)) return r;
            }
        }
        return MAS13;
    }
}
