package com.hospital.doctor.dto;

import com.hospital.doctor.entity.WorkingHours;
import jakarta.validation.constraints.NotNull;

import java.time.DayOfWeek;
import java.time.LocalTime;

/** One window of the weekly schedule, e.g. {"dayOfWeek":"MONDAY","startTime":"09:00","endTime":"13:00"}. */
public record WorkingHoursEntry(@NotNull DayOfWeek dayOfWeek, @NotNull LocalTime startTime,
                                @NotNull LocalTime endTime) {

    public static WorkingHoursEntry from(WorkingHours w) {
        return new WorkingHoursEntry(w.getDayOfWeek(), w.getStartTime(), w.getEndTime());
    }
}
