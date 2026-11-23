package com.hospital.appointment.client;

/**
 * The part of patient-service's response this service needs. Unknown JSON fields are ignored
 * (Spring Boot's default), so patient-service can add fields without breaking us: the
 * "tolerant reader" pattern. We keep our own copy instead of sharing a DTO library.
 */
public record PatientSummary(Long id, Long userId, String firstName, String lastName) {
}
