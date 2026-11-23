package com.hospital.doctor.dto;

import java.time.LocalDateTime;

/** A bookable time slot [start, end), hospital-local time. */
public record SlotResponse(LocalDateTime start, LocalDateTime end) {
}
