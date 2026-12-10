package com.Digi_Med.Hospital.Management.models;

public enum Sex {
    MALE("Male", "M"), FEMALE("Female", "F"), OTHER("Other", "O");

    private final String label;
    private final String letter;

    Sex(String label, String letter) {
        this.label = label;
        this.letter = letter;
    }

    public String label() { return label; }
    public String letter() { return letter; }
}
