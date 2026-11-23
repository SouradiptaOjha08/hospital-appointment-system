package com.hospital.appointment.exception;

import com.hospital.appointment.entity.AppointmentStatus;

public class InvalidStatusTransitionException extends ConflictException {

    public InvalidStatusTransitionException(AppointmentStatus from, AppointmentStatus to) {
        super("INVALID_STATUS_TRANSITION", "Cannot change an appointment from " + from + " to " + to);
    }
}
