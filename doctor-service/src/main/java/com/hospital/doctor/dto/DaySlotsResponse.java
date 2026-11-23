package com.hospital.doctor.dto;

import java.time.LocalDate;
import java.util.List;

/**
 * All slots a doctor's SCHEDULE offers on one day. It does not know about bookings
 * (those live in appointment-service), which is exactly why it can be cached safely:
 * it only changes when the schedule, leave or slot length changes, and those evict it.
 */
public record DaySlotsResponse(Long doctorId, LocalDate date, int slotLengthMinutes, boolean doctorActive,
                               boolean onLeave, List<SlotResponse> slots) {
}
