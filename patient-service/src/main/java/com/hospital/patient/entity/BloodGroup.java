package com.hospital.patient.entity;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

import java.util.Arrays;

/**
 * Stored in the DB by enum name (A_POSITIVE), shown in JSON as the familiar label ("A+").
 */
public enum BloodGroup {
    A_POSITIVE("A+"), A_NEGATIVE("A-"),
    B_POSITIVE("B+"), B_NEGATIVE("B-"),
    AB_POSITIVE("AB+"), AB_NEGATIVE("AB-"),
    O_POSITIVE("O+"), O_NEGATIVE("O-");

    private final String label;

    BloodGroup(String label) {
        this.label = label;
    }

    @JsonValue
    public String label() {
        return label;
    }

    /** Accepts "A+" as well as "A_POSITIVE". */
    @JsonCreator
    public static BloodGroup fromJson(String value) {
        return Arrays.stream(values())
                .filter(b -> b.label.equalsIgnoreCase(value) || b.name().equalsIgnoreCase(value))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown blood group: " + value));
    }
}
