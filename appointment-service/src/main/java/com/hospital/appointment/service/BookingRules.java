package com.hospital.appointment.service;

import com.hospital.appointment.exception.BusinessRuleException;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Time-based rules, all against the hospital's clock (injected, so tests can control "now").
 * Slot times are hospital-local LocalDateTime values, e.g. 2026-12-02T10:30 in Asia/Kolkata.
 */
@Component
public class BookingRules {

    /** Rule 3: bookable horizon. */
    public static final Duration BOOKING_HORIZON = Duration.ofDays(30);
    /** Rule 5: patients may cancel (or reschedule) no later than this before the slot. */
    public static final Duration PATIENT_CANCELLATION_CUTOFF = Duration.ofHours(2);

    private final Clock clock;

    public BookingRules(Clock clock) {
        this.clock = clock;
    }

    public LocalDateTime now() {
        return LocalDateTime.now(clock);
    }

    /** Future, and within the next 30 days. (Working hours and leave are checked by doctor-service.) */
    public void checkBookable(LocalDateTime slotStart) {
        LocalDateTime now = now();
        if (!slotStart.isAfter(now)) {
            throw new BusinessRuleException("SLOT_IN_PAST", "The slot " + slotStart + " is in the past");
        }
        if (slotStart.isAfter(now.plus(BOOKING_HORIZON))) {
            throw new BusinessRuleException("SLOT_TOO_FAR_AHEAD",
                    "Appointments can be booked at most " + BOOKING_HORIZON.toDays() + " days ahead");
        }
    }

    public void checkPatientMayStillChange(LocalDateTime slotStart) {
        if (now().plus(PATIENT_CANCELLATION_CUTOFF).isAfter(slotStart)) {
            throw new BusinessRuleException("CANCELLATION_WINDOW_PASSED",
                    "Patients can cancel or reschedule up to " + PATIENT_CANCELLATION_CUTOFF.toHours()
                            + " hours before the appointment");
        }
    }

    /** A doctor cannot mark an appointment COMPLETED or NO_SHOW before it has started. */
    public void checkHasStarted(LocalDateTime slotStart) {
        if (now().isBefore(slotStart)) {
            throw new BusinessRuleException("APPOINTMENT_NOT_STARTED", "The appointment has not started yet");
        }
    }
}
