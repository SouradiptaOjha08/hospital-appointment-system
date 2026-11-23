package com.hospital.appointment.client;

/** The part of doctor-service's doctor view this service needs. */
public record DoctorSummary(Long id, Long userId, Long departmentId, String firstName, String lastName,
                            int slotLengthMinutes, boolean active) {
}
