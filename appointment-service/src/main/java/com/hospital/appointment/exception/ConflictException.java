package com.hospital.appointment.exception;

/**
 * The request conflicts with the CURRENT STATE of other data (slot already booked, patient
 * already busy, status cannot move that way). Mapped to HTTP 409 with a machine-readable {@code code}.
 */
public class ConflictException extends RuntimeException {

    private final String code;

    public ConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
