package com.hospital.doctor.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record LeaveRequest(@NotNull LocalDate date, @Size(max = 255) String reason) {
}
