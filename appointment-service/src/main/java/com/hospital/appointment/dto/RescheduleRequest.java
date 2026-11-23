package com.hospital.appointment.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDateTime;

/** Move to another slot of the SAME doctor. */
public record RescheduleRequest(@NotNull LocalDateTime newSlotStart) {
}
