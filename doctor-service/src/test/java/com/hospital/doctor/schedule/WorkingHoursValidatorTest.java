package com.hospital.doctor.schedule;

import com.hospital.doctor.dto.WorkingHoursEntry;
import com.hospital.doctor.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.time.LocalTime;
import java.util.List;

import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.TUESDAY;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkingHoursValidatorTest {

    @Test
    void acceptsTouchingWindowsAndSameTimesOnDifferentDays() {
        assertThatCode(() -> WorkingHoursValidator.validate(List.of(
                entry(MONDAY, 9, 13), entry(MONDAY, 13, 17), entry(TUESDAY, 9, 13))))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsOverlapOnTheSameDay() {
        assertThatThrownBy(() -> WorkingHoursValidator.validate(List.of(entry(MONDAY, 14, 17), entry(MONDAY, 9, 15))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("MONDAY")
                .hasMessageContaining("overlap");
    }

    @Test
    void rejectsEmptyOrBackwardsWindow() {
        assertThatThrownBy(() -> WorkingHoursValidator.validate(List.of(entry(TUESDAY, 13, 13))))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("endTime must be after startTime");
    }

    private static WorkingHoursEntry entry(java.time.DayOfWeek day, int from, int to) {
        return new WorkingHoursEntry(day, LocalTime.of(from, 0), LocalTime.of(to, 0));
    }
}
