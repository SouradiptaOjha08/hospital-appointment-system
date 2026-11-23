package com.hospital.doctor.schedule;

import com.hospital.doctor.dto.WorkingHoursEntry;
import com.hospital.doctor.exception.BadRequestException;

import java.time.DayOfWeek;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Rules across entries that field annotations cannot express. */
public final class WorkingHoursValidator {

    private WorkingHoursValidator() {
    }

    /** Each window must end after it starts, and windows on the same day must not overlap. */
    public static void validate(List<WorkingHoursEntry> entries) {
        for (WorkingHoursEntry e : entries) {
            if (!e.endTime().isAfter(e.startTime())) {
                throw new BadRequestException(e.dayOfWeek() + ": endTime must be after startTime");
            }
        }
        Map<DayOfWeek, List<WorkingHoursEntry>> byDay = entries.stream()
                .collect(Collectors.groupingBy(WorkingHoursEntry::dayOfWeek));
        byDay.forEach((day, windows) -> {
            List<WorkingHoursEntry> sorted = windows.stream()
                    .sorted(Comparator.comparing(WorkingHoursEntry::startTime)).toList();
            for (int i = 1; i < sorted.size(); i++) {
                if (sorted.get(i).startTime().isBefore(sorted.get(i - 1).endTime())) {
                    throw new BadRequestException(day + ": working hours " + sorted.get(i - 1).startTime() + "-"
                            + sorted.get(i - 1).endTime() + " and " + sorted.get(i).startTime() + "-"
                            + sorted.get(i).endTime() + " overlap");
                }
            }
        });
    }
}
