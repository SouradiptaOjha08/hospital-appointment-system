package com.hospital.appointment.service;

import com.hospital.appointment.dto.AppointmentResponse;
import com.hospital.appointment.dto.BookingResult;
import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.entity.IdempotencyRecord;
import com.hospital.appointment.exception.BusinessRuleException;
import com.hospital.appointment.exception.ConflictException;
import com.hospital.appointment.exception.ResourceNotFoundException;
import com.hospital.appointment.repository.AppointmentRepository;
import com.hospital.appointment.repository.IdempotencyRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

/**
 * The short database transactions of booking and rescheduling. Every remote call has already been
 * made by {@link BookingService} BEFORE we get here, so a DB connection is never held while waiting
 * on another service.
 */
@Service
public class AppointmentWriter {

    private static final Logger log = LoggerFactory.getLogger(AppointmentWriter.class);

    private final AppointmentRepository appointments;
    private final IdempotencyRecordRepository idempotencyRecords;

    public AppointmentWriter(AppointmentRepository appointments, IdempotencyRecordRepository idempotencyRecords) {
        this.appointments = appointments;
        this.idempotencyRecords = idempotencyRecords;
    }

    /**
     * 1. Claim the Idempotency-Key FIRST: a concurrent duplicate blocks on its unique index until we
     *    commit, then fails and replays our result (instead of getting a misleading "slot taken").
     * 2. Rule 2: the patient must be free in [start, end).
     * 3. Insert: the unique index (doctor_id, slot_start, active_slot) rejects a second live booking.
     */
    @Transactional
    public AppointmentResponse insertBooking(Appointment appointment, String idempotencyKey, Long userId,
                                             String requestHash) {
        IdempotencyRecord record = null;
        if (idempotencyKey != null) {
            record = claimKey(new IdempotencyRecord(idempotencyKey, userId, requestHash));
        }
        checkPatientFree(appointment.getPatientId(), appointment.getSlotStart(), appointment.getSlotEnd());
        Appointment saved = insert(appointment);
        if (record != null) {
            record.completeWith(saved.getId());
        }
        log.info("Booked appointment id={} doctor={} patient={} slot={}", saved.getId(), saved.getDoctorId(),
                saved.getPatientId(), saved.getSlotStart());
        return AppointmentResponse.from(saved);
    }

    /**
     * The earlier result for this key, if a request with it has COMMITTED. Same key with a different
     * request body is rejected (422): the client is misusing the key.
     */
    @Transactional(readOnly = true)
    public Optional<BookingResult> findPrevious(String idempotencyKey, Long userId, String requestHash) {
        return idempotencyRecords.findByKeyAndUserId(idempotencyKey, userId).map(record -> {
            if (!record.getRequestHash().equals(requestHash)) {
                throw new BusinessRuleException("IDEMPOTENCY_KEY_REUSED",
                        "This Idempotency-Key was already used for a different request");
            }
            Appointment appointment = appointments.findById(record.getAppointmentId())
                    .orElseThrow(() -> new ResourceNotFoundException(
                            "Appointment " + record.getAppointmentId() + " not found"));
            return new BookingResult.Replayed(AppointmentResponse.from(appointment));
        });
    }

    /**
     * Rule 6: reschedule = cancel + rebook in ONE transaction. If the new slot is taken, the whole
     * transaction rolls back and the original appointment stays exactly as it was.
     */
    @Transactional
    public AppointmentResponse reschedule(Long appointmentId, long expectedVersion, LocalDateTime newStart,
                                          LocalDateTime newEnd) {
        Appointment old = appointments.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment " + appointmentId + " not found"));
        if (old.getVersion() != expectedVersion) {
            // changed between our checks (outside the transaction) and now
            throw new ObjectOptimisticLockingFailureException(Appointment.class, appointmentId);
        }
        old.cancel("Rescheduled to " + newStart);
        appointments.saveAndFlush(old);            // frees the old slot BEFORE the new insert
        checkPatientFree(old.getPatientId(), newStart, newEnd);
        return AppointmentResponse.from(insert(old.rebookAt(newStart, newEnd)));
    }

    private IdempotencyRecord claimKey(IdempotencyRecord record) {
        try {
            return idempotencyRecords.saveAndFlush(record);
        } catch (DataIntegrityViolationException e) {
            if (Constraints.violated(e, Constraints.IDEMPOTENCY_KEY)) {
                log.info("Idempotency-Key {} of user {} was claimed by a concurrent request; replaying",
                        record.getKey(), record.getUserId());
                throw new DuplicateIdempotencyKeyException();
            }
            throw e;
        }
    }

    private void checkPatientFree(Long patientId, LocalDateTime start, LocalDateTime end) {
        if (appointments.existsOverlapping(patientId, AppointmentStatus.openStatuses(), start, end)) {
            throw new ConflictException("PATIENT_HAS_OVERLAPPING_APPOINTMENT",
                    "The patient already has an appointment overlapping " + start + " - " + end);
        }
    }

    private Appointment insert(Appointment appointment) {
        try {
            return appointments.saveAndFlush(appointment);   // flush now so the unique index is checked HERE
        } catch (DataIntegrityViolationException e) {
            if (Constraints.violated(e, Constraints.DOCTOR_SLOT)) {
                log.info("Slot {} of doctor {} already taken; rejected booking for patient {}",
                        appointment.getSlotStart(), appointment.getDoctorId(), appointment.getPatientId());
                throw new ConflictException("SLOT_ALREADY_BOOKED", "This slot has just been booked by someone else");
            }
            throw e;
        }
    }
}
