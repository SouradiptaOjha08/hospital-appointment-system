package com.hospital.appointment.service;

import org.springframework.dao.DataIntegrityViolationException;

import java.util.Locale;

/** Tells which unique constraint a DataIntegrityViolationException came from (H2 and MySQL name it in the message). */
final class Constraints {

    static final String DOCTOR_SLOT = "uk_appointments_doctor_slot";
    static final String IDEMPOTENCY_KEY = "uk_idempotency_key_user";

    private Constraints() {
    }

    static boolean violated(DataIntegrityViolationException ex, String constraintName) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().toLowerCase(Locale.ROOT).contains(constraintName)) {
                return true;
            }
        }
        return false;
    }
}
