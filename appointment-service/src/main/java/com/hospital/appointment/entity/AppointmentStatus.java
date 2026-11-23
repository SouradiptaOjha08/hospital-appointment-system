package com.hospital.appointment.entity;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * The appointment lifecycle, modelled in ONE place:
 * <pre>
 *   BOOKED ──► CONFIRMED ──► COMPLETED
 *     │            ├──────► NO_SHOW
 *     └──► CANCELLED ◄──┘
 * </pre>
 * COMPLETED, CANCELLED and NO_SHOW are final.
 */
public enum AppointmentStatus {
    BOOKED,
    CONFIRMED,
    COMPLETED,
    CANCELLED,
    NO_SHOW;

    /** Java 21 switch expression: the compiler checks every constant is handled. */
    public Set<AppointmentStatus> allowedNext() {
        return switch (this) {
            case BOOKED -> EnumSet.of(CONFIRMED, CANCELLED);
            case CONFIRMED -> EnumSet.of(COMPLETED, CANCELLED, NO_SHOW);
            case COMPLETED, CANCELLED, NO_SHOW -> EnumSet.noneOf(AppointmentStatus.class);
        };
    }

    public boolean canTransitionTo(AppointmentStatus target) {
        return allowedNext().contains(target);
    }

    /** Does an appointment in this status occupy the doctor's slot? Only a cancelled one frees it. */
    public boolean holdsSlot() {
        return this != CANCELLED;
    }

    /** Still upcoming and changeable by the patient: BOOKED or CONFIRMED. */
    public boolean isOpen() {
        return this == BOOKED || this == CONFIRMED;
    }

    public static Set<AppointmentStatus> openStatuses() {
        return EnumSet.copyOf(Arrays.stream(values()).filter(AppointmentStatus::isOpen).toList());
    }
}
