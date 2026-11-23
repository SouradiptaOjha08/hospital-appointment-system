package com.hospital.appointment.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/**
 * Remembers an Idempotency-Key per user, with a hash of the request body and the appointment it
 * created. Unique on (idempotency_key, user_id): each user has their own key space, so one user
 * cannot replay (and read) another user's booking by guessing a key.
 */
@Entity
@Table(name = "idempotency_keys")
public class IdempotencyRecord extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "idempotency_key", nullable = false, length = 100, updatable = false)
    private String key;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    /** SHA-256 of the request, to detect the same key reused for a DIFFERENT request. */
    @Column(name = "request_hash", nullable = false, length = 64, updatable = false)
    private String requestHash;

    @Column(name = "appointment_id")
    private Long appointmentId;

    protected IdempotencyRecord() {
        // for JPA
    }

    public IdempotencyRecord(String key, Long userId, String requestHash) {
        this.key = key;
        this.userId = userId;
        this.requestHash = requestHash;
    }

    public void completeWith(Long appointmentId) {
        this.appointmentId = appointmentId;
    }

    public String getKey() {
        return key;
    }

    public Long getUserId() {
        return userId;
    }

    public String getRequestHash() {
        return requestHash;
    }

    public Long getAppointmentId() {
        return appointmentId;
    }
}
