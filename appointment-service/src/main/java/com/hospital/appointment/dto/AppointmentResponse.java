package com.hospital.appointment.dto;

import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;

import java.time.Instant;
import java.time.LocalDateTime;

public record AppointmentResponse(
        Long id,
        Long patientId,
        Long doctorId,
        LocalDateTime slotStart,
        LocalDateTime slotEnd,
        AppointmentStatus status,
        String reason,
        String cancellationReason,
        Long rescheduledFromId,
        Long version,
        Instant createdAt,
        Instant updatedAt) {

    public static AppointmentResponse from(Appointment a) {
        return new AppointmentResponse(a.getId(), a.getPatientId(), a.getDoctorId(), a.getSlotStart(), a.getSlotEnd(),
                a.getStatus(), a.getReason(), a.getCancellationReason(), a.getRescheduledFromId(), a.getVersion(),
                a.getCreatedAt(), a.getUpdatedAt());
    }
}
