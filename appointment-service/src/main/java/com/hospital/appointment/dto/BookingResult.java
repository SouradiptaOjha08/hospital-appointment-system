package com.hospital.appointment.dto;

/**
 * Outcome of POST /api/appointments. A sealed interface: the compiler knows these are the only
 * two cases, so the controller's switch over them needs no default branch (Java 21).
 */
public sealed interface BookingResult {

    AppointmentResponse appointment();

    /** A new appointment was created by this request. */
    record Created(AppointmentResponse appointment) implements BookingResult {
    }

    /** Same Idempotency-Key as an earlier request: nothing new was created, the earlier result is returned. */
    record Replayed(AppointmentResponse appointment) implements BookingResult {
    }
}
