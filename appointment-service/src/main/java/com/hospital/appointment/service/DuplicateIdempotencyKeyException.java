package com.hospital.appointment.service;

/**
 * Internal signal: another request with the same Idempotency-Key committed first. The booking
 * transaction is rolled back and the caller replays the committed result in a new transaction.
 */
class DuplicateIdempotencyKeyException extends RuntimeException {

    DuplicateIdempotencyKeyException() {
        super("Idempotency key already used", null, false, false);
    }
}
