package com.hospital.appointment.dto;

import com.hospital.appointment.entity.AppointmentStatus;
import jakarta.validation.constraints.NotNull;

/** CONFIRMED, COMPLETED or NO_SHOW. (Cancelling has its own endpoint with its own rules.) */
public record StatusChangeRequest(@NotNull AppointmentStatus status) {
}
