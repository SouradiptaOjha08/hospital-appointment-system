package com.hospital.doctor.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import com.hospital.doctor.dto.DaySlotsResponse;
import com.hospital.doctor.dto.SlotValidationResponse;
import com.hospital.doctor.service.SlotService;
import com.hospital.doctor.service.SlotValidationService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/doctors/{id}/slots")
@Tag(name = "Slots", description = "Slots generated from the schedule; validation for appointment-service")
public class SlotController {

    private final SlotService slotService;
    private final SlotValidationService slotValidationService;

    public SlotController(SlotService slotService, SlotValidationService slotValidationService) {
        this.slotService = slotService;
        this.slotValidationService = slotValidationService;
    }

    /** GET /api/doctors/1/slots?date=2026-12-01 (schedule slots; bookings are subtracted by appointment-service) */
    @GetMapping
    public DaySlotsResponse slots(@PathVariable Long id,
                                  @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return slotService.getSlots(id, date);
    }

    /** GET /api/doctors/1/slots/validate?start=2026-12-01T10:30 (used by appointment-service before booking) */
    @GetMapping("/validate")
    public SlotValidationResponse validate(@PathVariable Long id,
                                           @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                           LocalDateTime start) {
        return slotValidationService.validate(id, start);
    }
}
