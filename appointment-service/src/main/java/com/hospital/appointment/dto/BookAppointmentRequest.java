package com.hospital.appointment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * {"doctorId":1,"slotStart":"2026-12-02T10:30","reason":"Chest pain"}.
 * {@code patientId} is only used when an ADMIN books on behalf of a patient; a PATIENT always
 * books for themself (their identity comes from the token).
 */
public record BookAppointmentRequest(
        @NotNull @Positive Long doctorId,
        @NotNull LocalDateTime slotStart,
        @Positive Long patientId,
        @Size(max = 500) String reason) {
}
