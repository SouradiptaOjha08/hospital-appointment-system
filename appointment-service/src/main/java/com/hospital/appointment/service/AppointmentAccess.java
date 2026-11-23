package com.hospital.appointment.service;

import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.security.CurrentUser;
import org.springframework.security.access.AccessDeniedException;

/** Rule 10 (role rules) for one appointment, in one place. */
final class AppointmentAccess {

    private AppointmentAccess() {
    }

    static boolean isPatientOwner(CurrentUser user, Appointment a) {
        return user.hasRole("PATIENT") && a.getPatientUserId().equals(user.userId());
    }

    static boolean isDoctorOwner(CurrentUser user, Appointment a) {
        return user.hasRole("DOCTOR") && a.getDoctorUserId() != null && a.getDoctorUserId().equals(user.userId());
    }

    /** Admin, the patient, or the doctor of this appointment. */
    static void checkCanView(CurrentUser user, Appointment a) {
        if (!(user.isAdmin() || isPatientOwner(user, a) || isDoctorOwner(user, a))) {
            throw new AccessDeniedException("Not your appointment");
        }
    }

    /** Admin or the patient (doctors do not cancel or reschedule in this system). */
    static void checkCanCancel(CurrentUser user, Appointment a) {
        if (!(user.isAdmin() || isPatientOwner(user, a))) {
            throw new AccessDeniedException("Only the patient or an admin can cancel");
        }
    }

    /** Admin or the doctor of this appointment. */
    static void checkCanChangeStatus(CurrentUser user, Appointment a) {
        if (!(user.isAdmin() || isDoctorOwner(user, a))) {
            throw new AccessDeniedException("Only the appointment's doctor or an admin can change its status");
        }
    }
}
