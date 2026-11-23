package com.hospital.appointment.entity;

import com.hospital.appointment.exception.InvalidStatusTransitionException;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;

/**
 * One booking.
 * <p>
 * <b>Double-booking protection</b>: a unique index on (doctor_id, slot_start, active_slot).
 * {@code activeSlot} is TRUE while the appointment holds the slot and NULL once it is cancelled.
 * A unique index allows any number of NULLs (MySQL and H2), so a cancelled slot can be booked again,
 * but two live bookings of the same slot are impossible, even with many app replicas racing.
 * <p>
 * <b>Lost-update protection</b>: {@code @Version} (in BaseEntity). If a doctor confirms while the
 * patient cancels, the second write fails instead of silently overwriting the first.
 * <p>
 * patient_user_id / doctor_user_id copy the login ids from the other services, so "my appointments"
 * queries and ownership checks need no remote call (a deliberate denormalisation).
 */
@Entity
@Table(name = "appointments")
public class Appointment extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "patient_id", nullable = false, updatable = false)
    private Long patientId;

    @Column(name = "patient_user_id", nullable = false, updatable = false)
    private Long patientUserId;

    @Column(name = "doctor_id", nullable = false, updatable = false)
    private Long doctorId;

    @Column(name = "doctor_user_id", updatable = false)
    private Long doctorUserId;

    @Column(name = "slot_start", nullable = false, updatable = false)
    private LocalDateTime slotStart;

    @Column(name = "slot_end", nullable = false, updatable = false)
    private LocalDateTime slotEnd;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    /** TRUE while holding the slot, NULL when cancelled. Never FALSE (see class comment). */
    @Column(name = "active_slot")
    private Boolean activeSlot;

    @Column(length = 500)
    private String reason;

    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    @Column(name = "rescheduled_from_id", updatable = false)
    private Long rescheduledFromId;

    protected Appointment() {
        // for JPA
    }

    private Appointment(Long patientId, Long patientUserId, Long doctorId, Long doctorUserId,
                        LocalDateTime slotStart, LocalDateTime slotEnd, String reason, Long rescheduledFromId) {
        this.patientId = patientId;
        this.patientUserId = patientUserId;
        this.doctorId = doctorId;
        this.doctorUserId = doctorUserId;
        this.slotStart = slotStart;
        this.slotEnd = slotEnd;
        this.reason = reason;
        this.rescheduledFromId = rescheduledFromId;
        this.status = AppointmentStatus.BOOKED;
        this.activeSlot = Boolean.TRUE;
    }

    public static Appointment book(Long patientId, Long patientUserId, Long doctorId, Long doctorUserId,
                                   LocalDateTime slotStart, LocalDateTime slotEnd, String reason) {
        return new Appointment(patientId, patientUserId, doctorId, doctorUserId, slotStart, slotEnd, reason, null);
    }

    /** A new BOOKED appointment for the same patient and doctor, pointing back to this one. */
    public Appointment rebookAt(LocalDateTime newStart, LocalDateTime newEnd) {
        return new Appointment(patientId, patientUserId, doctorId, doctorUserId, newStart, newEnd, reason, id);
    }

    /** The only way to change status: rejects any move the lifecycle does not allow. */
    public void transitionTo(AppointmentStatus target) {
        if (!status.canTransitionTo(target)) {
            throw new InvalidStatusTransitionException(status, target);
        }
        status = target;
        activeSlot = target.holdsSlot() ? Boolean.TRUE : null;
    }

    public void cancel(String cancellationReason) {
        transitionTo(AppointmentStatus.CANCELLED);
        this.cancellationReason = cancellationReason;
    }

    public boolean overlaps(LocalDateTime start, LocalDateTime end) {
        return slotStart.isBefore(end) && slotEnd.isAfter(start);
    }

    public Long getId() {
        return id;
    }

    public Long getPatientId() {
        return patientId;
    }

    public Long getPatientUserId() {
        return patientUserId;
    }

    public Long getDoctorId() {
        return doctorId;
    }

    public Long getDoctorUserId() {
        return doctorUserId;
    }

    public LocalDateTime getSlotStart() {
        return slotStart;
    }

    public LocalDateTime getSlotEnd() {
        return slotEnd;
    }

    public AppointmentStatus getStatus() {
        return status;
    }

    public Boolean getActiveSlot() {
        return activeSlot;
    }

    public String getReason() {
        return reason;
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public Long getRescheduledFromId() {
        return rescheduledFromId;
    }
}
