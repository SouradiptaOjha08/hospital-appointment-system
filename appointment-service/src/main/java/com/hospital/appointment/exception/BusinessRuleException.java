package com.hospital.appointment.exception;

/**
 * The request is well-formed but breaks a business rule (slot in the past, more than 30 days
 * ahead, cancellation window passed ...). Mapped to HTTP 422 with a machine-readable {@code code}.
 */
public class BusinessRuleException extends RuntimeException {

    private final String code;

    public BusinessRuleException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
