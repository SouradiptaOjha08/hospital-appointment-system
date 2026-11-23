package com.hospital.auth.entity;

/** The three roles of the system. Stored as a string; issued in the JWT "roles" claim. */
public enum Role {
    PATIENT,
    DOCTOR,
    ADMIN
}
