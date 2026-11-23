package com.hospital.doctor.dto;

import java.time.LocalDateTime;

/**
 * Answer to "can this doctor be booked at this start time?", called by appointment-service.
 * When valid, {@code end} is the slot end (start + slot length); otherwise {@code reason} says why.
 */
public record SlotValidationResponse(Long doctorId, LocalDateTime start, LocalDateTime end, boolean valid,
                                     Reason reason) {

    public enum Reason {
        DOCTOR_INACTIVE,
        ON_LEAVE,
        /** Inside working hours but not on a slot boundary, e.g. 10:10 when slots are 10:00, 10:30. */
        NOT_A_SLOT_START,
        OUTSIDE_WORKING_HOURS
    }

    public static SlotValidationResponse ok(Long doctorId, LocalDateTime start, LocalDateTime end) {
        return new SlotValidationResponse(doctorId, start, end, true, null);
    }

    public static SlotValidationResponse rejected(Long doctorId, LocalDateTime start, Reason reason) {
        return new SlotValidationResponse(doctorId, start, null, false, reason);
    }
}
