package com.hospital.doctor.schedule;

import com.hospital.doctor.dto.SlotResponse;
import com.hospital.doctor.dto.WorkingHoursEntry;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Pure function: cuts working windows into fixed-length slots.
 * Example: 09:00-10:40 with 30-minute slots -> 09:00, 09:30, 10:00 (10:30-11:00 does not fit, dropped).
 * Works in minutes-of-day, so a window ending near midnight can never wrap around.
 */
public final class SlotGenerator {

    private SlotGenerator() {
    }

    public static List<SlotResponse> generate(LocalDate date, List<WorkingHoursEntry> windows, int slotLengthMinutes) {
        if (slotLengthMinutes <= 0) {
            throw new IllegalArgumentException("slotLengthMinutes must be positive");
        }
        List<SlotResponse> slots = new ArrayList<>();
        windows.stream()
                .filter(w -> w.dayOfWeek() == date.getDayOfWeek())
                .sorted(Comparator.comparing(WorkingHoursEntry::startTime))
                .forEach(w -> {
                    int end = minutes(w.endTime());
                    for (int start = minutes(w.startTime()); start + slotLengthMinutes <= end; start += slotLengthMinutes) {
                        LocalDateTime slotStart = date.atStartOfDay().plusMinutes(start);
                        slots.add(new SlotResponse(slotStart, slotStart.plusMinutes(slotLengthMinutes)));
                    }
                });
        return slots;
    }

    private static int minutes(LocalTime time) {
        return time.toSecondOfDay() / 60;
    }
}
