package com.hospital.appointment.client;

import com.hospital.appointment.exception.ResourceNotFoundException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Resilient wrapper around {@link DoctorClient}; same pattern as {@link PatientDirectory}. */
@Component
public class DoctorDirectory {

    static final String NAME = "doctorService";

    private final DoctorClient client;

    public DoctorDirectory(DoctorClient client) {
        this.client = client;
    }

    @Retry(name = NAME, fallbackMethod = "byIdFallback")
    @CircuitBreaker(name = NAME)
    public DoctorSummary byId(Long doctorId) {
        return client.byId(doctorId);
    }

    @Retry(name = NAME, fallbackMethod = "validateFallback")
    @CircuitBreaker(name = NAME)
    public SlotValidation validateSlot(Long doctorId, LocalDateTime start) {
        return client.validateSlot(doctorId, start);
    }

    @Retry(name = NAME, fallbackMethod = "slotsFallback")
    @CircuitBreaker(name = NAME)
    public DaySlots slots(Long doctorId, LocalDate date) {
        return client.slots(doctorId, date);
    }

    DoctorSummary byIdFallback(Long doctorId, Throwable t) {
        throw translate(doctorId, t);
    }

    SlotValidation validateFallback(Long doctorId, LocalDateTime start, Throwable t) {
        throw translate(doctorId, t);
    }

    DaySlots slotsFallback(Long doctorId, LocalDate date, Throwable t) {
        throw translate(doctorId, t);
    }

    private static RuntimeException translate(Long doctorId, Throwable t) {
        if (t instanceof DownstreamNotFoundException) {
            return new ResourceNotFoundException("Doctor " + doctorId + " not found");
        }
        return PatientDirectory.translate(t, "doctor-service");
    }
}
