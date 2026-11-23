package com.hospital.patient.exception;

/** The request clashes with existing state (duplicate, still in use ...). Mapped to HTTP 409. */
public class ConflictException extends RuntimeException {

    public ConflictException(String message) {
        super(message);
    }
}
