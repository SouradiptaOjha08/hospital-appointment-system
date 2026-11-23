package com.hospital.appointment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;

import java.time.LocalDate;
import java.time.LocalDateTime;

@FeignClient(name = "doctor-service", url = "${hospital.clients.doctor-service-url}", configuration = FeignConfig.class)
public interface DoctorClient {

    @GetMapping("/api/doctors/{id}")
    DoctorSummary byId(@PathVariable("id") Long id);

    @GetMapping("/api/doctors/{id}/slots/validate")
    SlotValidation validateSlot(@PathVariable("id") Long id,
                                @RequestParam("start") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME)
                                LocalDateTime start);

    @GetMapping("/api/doctors/{id}/slots")
    DaySlots slots(@PathVariable("id") Long id,
                   @RequestParam("date") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date);
}
