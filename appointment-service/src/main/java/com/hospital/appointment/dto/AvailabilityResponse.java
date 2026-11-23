package com.hospital.appointment.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Slots that can be booked right now: schedule slots minus taken ones minus past ones. */
public record AvailabilityResponse(Long doctorId, LocalDate date, boolean doctorActive, boolean onLeave,
                                   List<Slot> available) {

    public record Slot(LocalDateTime start, LocalDateTime end) {
    }
}
