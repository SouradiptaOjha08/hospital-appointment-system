package com.hospital.appointment.repository;

import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.Collection;

/** Optional list filters; a null filter is skipped by Specification.allOf(). */
public final class AppointmentSpecifications {

    private AppointmentSpecifications() {
    }

    public static Specification<Appointment> patientUser(Long userId) {
        return equal("patientUserId", userId);
    }

    public static Specification<Appointment> doctorUser(Long userId) {
        return equal("doctorUserId", userId);
    }

    public static Specification<Appointment> patient(Long patientId) {
        return equal("patientId", patientId);
    }

    public static Specification<Appointment> doctor(Long doctorId) {
        return equal("doctorId", doctorId);
    }

    public static Specification<Appointment> statusIn(Collection<AppointmentStatus> statuses) {
        return statuses == null || statuses.isEmpty() ? null : (root, query, cb) -> root.get("status").in(statuses);
    }

    /** slotStart >= from */
    public static Specification<Appointment> startsFrom(LocalDateTime from) {
        return from == null ? null : (root, query, cb) -> cb.greaterThanOrEqualTo(root.get("slotStart"), from);
    }

    /** slotStart < before */
    public static Specification<Appointment> startsBefore(LocalDateTime before) {
        return before == null ? null : (root, query, cb) -> cb.lessThan(root.get("slotStart"), before);
    }

    private static Specification<Appointment> equal(String attribute, Object value) {
        return value == null ? null : (root, query, cb) -> cb.equal(root.get(attribute), value);
    }
}
