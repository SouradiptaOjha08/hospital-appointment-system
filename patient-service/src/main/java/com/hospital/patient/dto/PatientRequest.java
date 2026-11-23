package com.hospital.patient.dto;

import com.hospital.patient.entity.BloodGroup;
import com.hospital.patient.entity.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** Body for creating or replacing (PUT) a patient profile. */
public record PatientRequest(
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotNull @Past LocalDate dateOfBirth,
        @NotNull Gender gender,
        @NotBlank @Pattern(regexp = PatientRequest.PHONE, message = "must be 10-15 digits, optional leading +")
        String phone,
        @NotBlank @Email @Size(max = 255) String email,
        BloodGroup bloodGroup,
        @Size(max = 100) String emergencyContactName,
        @Pattern(regexp = PatientRequest.PHONE, message = "must be 10-15 digits, optional leading +")
        String emergencyContactPhone) {

    static final String PHONE = "^\\+?[0-9]{10,15}$";
}
