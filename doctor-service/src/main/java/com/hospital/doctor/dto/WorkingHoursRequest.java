package com.hospital.doctor.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

/** Replaces the whole weekly schedule (PUT semantics). An empty list means "no working hours". */
public record WorkingHoursRequest(@NotNull @Size(max = 21) List<@Valid @NotNull WorkingHoursEntry> entries) {
}
