package com.hospital.appointment.client;

import java.time.LocalDateTime;

/** doctor-service's answer to "is this a bookable slot start?"; reason is set when not valid. */
public record SlotValidation(Long doctorId, LocalDateTime start, LocalDateTime end, boolean valid, String reason) {
}
