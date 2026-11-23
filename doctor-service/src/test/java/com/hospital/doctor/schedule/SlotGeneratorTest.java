package com.hospital.doctor.schedule;

import com.hospital.doctor.dto.SlotResponse;
import com.hospital.doctor.dto.WorkingHoursEntry;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

import static java.time.DayOfWeek.MONDAY;
import static java.time.DayOfWeek.TUESDAY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SlotGeneratorTest {

    private static final LocalDate A_MONDAY = LocalDate.of(2026, 11, 30);

    @ParameterizedTest(name = "{0}-{1} with {2} min slots -> {3} slots")
    @CsvSource({
            "09:00, 13:00, 30, 8",
            "09:00, 13:00, 15, 16",
            "09:00, 10:40, 30, 3",   // the last 40 minutes cannot hold a 30-minute slot twice: 10:30-11:00 dropped
            "09:00, 09:20, 30, 0",   // window shorter than one slot
            "16:00, 20:00, 20, 12"})
    void cutsWindowIntoWholeSlots(LocalTime start, LocalTime end, int length, int expected) {
        List<SlotResponse> slots = SlotGenerator.generate(A_MONDAY, List.of(new WorkingHoursEntry(MONDAY, start, end)),
                length);

        assertThat(slots).hasSize(expected);
        slots.forEach(s -> assertThat(s.end()).isEqualTo(s.start().plusMinutes(length)));
    }

    @Test
    void combinesSeveralWindowsInTimeOrderAndIgnoresOtherDays() {
        List<WorkingHoursEntry> windows = List.of(
                new WorkingHoursEntry(MONDAY, LocalTime.of(14, 0), LocalTime.of(15, 0)),
                new WorkingHoursEntry(TUESDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)),
                new WorkingHoursEntry(MONDAY, LocalTime.of(9, 0), LocalTime.of(10, 0)));

        List<SlotResponse> slots = SlotGenerator.generate(A_MONDAY, windows, 30);

        assertThat(slots).extracting(SlotResponse::start).containsExactly(
                LocalDateTime.of(2026, 11, 30, 9, 0), LocalDateTime.of(2026, 11, 30, 9, 30),
                LocalDateTime.of(2026, 11, 30, 14, 0), LocalDateTime.of(2026, 11, 30, 14, 30));
    }

    @Test
    void windowEndingAtMidnightDoesNotWrapAround() {
        List<SlotResponse> slots = SlotGenerator.generate(A_MONDAY,
                List.of(new WorkingHoursEntry(MONDAY, LocalTime.of(23, 0), LocalTime.of(23, 59))), 30);

        assertThat(slots).hasSize(1);
        assertThat(slots.getFirst().end()).isEqualTo(LocalDateTime.of(2026, 11, 30, 23, 30));
    }

    @Test
    void rejectsNonPositiveSlotLength() {
        assertThatThrownBy(() -> SlotGenerator.generate(A_MONDAY, List.of(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
