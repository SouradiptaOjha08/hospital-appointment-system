package com.hospital.appointment.exception;

/** Input that passes field validation but breaks a rule across fields. Mapped to HTTP 400. */
public class BadRequestException extends RuntimeException {

    public BadRequestException(String message) {
        super(message);
    }
}
