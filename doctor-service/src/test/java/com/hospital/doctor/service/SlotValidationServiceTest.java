package com.hospital.doctor.service;

import com.hospital.doctor.dto.DaySlotsResponse;
import com.hospital.doctor.dto.SlotResponse;
import com.hospital.doctor.dto.SlotValidationResponse;
import com.hospital.doctor.dto.SlotValidationResponse.Reason;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SlotValidationServiceTest {

    private static final LocalDate DAY = LocalDate.of(2026, 11, 30);
    private final SlotService slotService = mock(SlotService.class);
    private final SlotValidationService service = new SlotValidationService(slotService);

    @ParameterizedTest(name = "{0} -> valid={1}, reason={2}")
    @CsvSource({
            "09:00, true, ",
            "09:30, true, ",
            "09:10, false, NOT_A_SLOT_START",
            "08:30, false, OUTSIDE_WORKING_HOURS",
            "10:00, false, OUTSIDE_WORKING_HOURS"})   // 10:00 is the END of the last slot, not a start
    void checksStartAgainstGeneratedSlots(String time, boolean valid, Reason reason) {
        when(slotService.getSlots(1L, DAY)).thenReturn(day(true, false));

        SlotValidationResponse result = service.validate(1L, DAY.atTime(java.time.LocalTime.parse(time)));

        assertThat(result.valid()).isEqualTo(valid);
        assertThat(result.reason()).isEqualTo(reason);
        if (valid) {
            assertThat(result.end()).isEqualTo(result.start().plusMinutes(30));
        }
    }

    @Test
    void leaveAndInactiveDoctorAreReported() {
        when(slotService.getSlots(1L, DAY)).thenReturn(day(true, true));
        assertThat(service.validate(1L, DAY.atTime(9, 0)).reason()).isEqualTo(Reason.ON_LEAVE);

        when(slotService.getSlots(1L, DAY)).thenReturn(day(false, false));
        assertThat(service.validate(1L, DAY.atTime(9, 0)).reason()).isEqualTo(Reason.DOCTOR_INACTIVE);
    }

    private static DaySlotsResponse day(boolean active, boolean onLeave) {
        LocalDateTime nine = DAY.atTime(9, 0);
        List<SlotResponse> slots = active && !onLeave
                ? List.of(new SlotResponse(nine, nine.plusMinutes(30)),
                new SlotResponse(nine.plusMinutes(30), nine.plusMinutes(60)))
                : List.of();
        return new DaySlotsResponse(1L, DAY, 30, active, onLeave, slots);
    }
}
