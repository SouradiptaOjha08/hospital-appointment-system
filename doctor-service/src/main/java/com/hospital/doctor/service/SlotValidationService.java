package com.hospital.doctor.service;

import com.hospital.doctor.dto.DaySlotsResponse;
import com.hospital.doctor.dto.SlotResponse;
import com.hospital.doctor.dto.SlotValidationResponse;
import com.hospital.doctor.dto.SlotValidationResponse.Reason;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * "Is {@code start} a real slot of this doctor?" A separate bean from {@link SlotService} on purpose:
 * calling getSlots() through the Spring proxy is what makes the cache work. A call from inside the
 * same class (this.getSlots) would bypass the proxy and the cache.
 */
@Service
public class SlotValidationService {

    private final SlotService slotService;

    public SlotValidationService(SlotService slotService) {
        this.slotService = slotService;
    }

    public SlotValidationResponse validate(Long doctorId, LocalDateTime start) {
        DaySlotsResponse day = slotService.getSlots(doctorId, start.toLocalDate());
        if (!day.doctorActive()) {
            return SlotValidationResponse.rejected(doctorId, start, Reason.DOCTOR_INACTIVE);
        }
        if (day.onLeave()) {
            return SlotValidationResponse.rejected(doctorId, start, Reason.ON_LEAVE);
        }
        for (SlotResponse slot : day.slots()) {
            if (slot.start().equals(start)) {
                return SlotValidationResponse.ok(doctorId, start, slot.end());
            }
            if (start.isAfter(slot.start()) && start.isBefore(slot.end())) {
                return SlotValidationResponse.rejected(doctorId, start, Reason.NOT_A_SLOT_START);
            }
        }
        return SlotValidationResponse.rejected(doctorId, start, Reason.OUTSIDE_WORKING_HOURS);
    }
}
