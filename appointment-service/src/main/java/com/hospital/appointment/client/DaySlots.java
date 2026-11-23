package com.hospital.appointment.client;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** All slots the doctor's schedule offers on one day (without bookings). */
public record DaySlots(Long doctorId, LocalDate date, int slotLengthMinutes, boolean doctorActive, boolean onLeave,
                       List<Slot> slots) {

    public record Slot(LocalDateTime start, LocalDateTime end) {
    }
}
