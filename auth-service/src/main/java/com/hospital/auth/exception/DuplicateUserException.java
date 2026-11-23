package com.hospital.auth.exception;

/** Username or email already taken. Mapped to HTTP 409. */
public class DuplicateUserException extends RuntimeException {

    public DuplicateUserException(String message) {
        super(message);
    }
}
