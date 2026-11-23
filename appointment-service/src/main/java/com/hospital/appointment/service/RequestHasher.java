package com.hospital.appointment.service;

import com.hospital.appointment.dto.BookAppointmentRequest;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 fingerprint of a booking request: same key + different fingerprint = key misuse. */
final class RequestHasher {

    private RequestHasher() {
    }

    static String hash(BookAppointmentRequest r) {
        String canonical = r.doctorId() + "|" + r.slotStart() + "|" + r.patientId() + "|" + r.reason();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available in the JDK", e);
        }
    }
}
