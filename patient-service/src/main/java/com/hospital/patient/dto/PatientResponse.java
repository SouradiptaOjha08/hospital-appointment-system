package com.hospital.patient.dto;

import com.hospital.patient.entity.BloodGroup;
import com.hospital.patient.entity.Gender;
import com.hospital.patient.entity.Patient;

import java.time.Instant;
import java.time.LocalDate;

public record PatientResponse(
        Long id,
        Long userId,
        String firstName,
        String lastName,
        LocalDate dateOfBirth,
        Gender gender,
        String phone,
        String email,
        BloodGroup bloodGroup,
        String emergencyContactName,
        String emergencyContactPhone,
        Instant createdAt,
        Instant updatedAt) {

    public static PatientResponse from(Patient p) {
        return new PatientResponse(p.getId(), p.getUserId(), p.getFirstName(), p.getLastName(), p.getDateOfBirth(),
                p.getGender(), p.getPhone(), p.getEmail(), p.getBloodGroup(), p.getEmergencyContactName(),
                p.getEmergencyContactPhone(), p.getCreatedAt(), p.getUpdatedAt());
    }
}
