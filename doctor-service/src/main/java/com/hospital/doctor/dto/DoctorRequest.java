package com.hospital.doctor.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/**
 * Create/replace a doctor. {@code userId} (optional) links the DOCTOR login from auth-service.
 * {@code slotLengthMinutes} must divide an hour evenly (checked in the service).
 * {@code active} defaults to true when omitted.
 */
public record DoctorRequest(
        @Positive Long userId,
        @NotNull Long departmentId,
        @NotBlank @Size(max = 100) String firstName,
        @NotBlank @Size(max = 100) String lastName,
        @NotBlank @Size(max = 100) String specialization,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "must be 10-15 digits, optional leading +")
        String phone,
        @NotNull Integer slotLengthMinutes,
        Boolean active) {
}
