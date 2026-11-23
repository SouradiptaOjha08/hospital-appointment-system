package com.hospital.appointment.service;

import com.hospital.appointment.client.DoctorDirectory;
import com.hospital.appointment.client.DoctorSummary;
import com.hospital.appointment.client.PatientDirectory;
import com.hospital.appointment.client.PatientSummary;
import com.hospital.appointment.client.SlotValidation;
import com.hospital.appointment.dto.AppointmentResponse;
import com.hospital.appointment.dto.BookAppointmentRequest;
import com.hospital.appointment.dto.BookingResult;
import com.hospital.appointment.dto.RescheduleRequest;
import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.exception.BadRequestException;
import com.hospital.appointment.exception.BusinessRuleException;
import com.hospital.appointment.exception.ConflictException;
import com.hospital.appointment.exception.InvalidStatusTransitionException;
import com.hospital.appointment.exception.ResourceNotFoundException;
import com.hospital.appointment.repository.AppointmentRepository;
import com.hospital.appointment.security.CurrentUser;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.regex.Pattern;

/**
 * Orchestrates booking and rescheduling: remote checks first (no transaction open), then one short
 * write transaction in {@link AppointmentWriter}.
 */
@Service
public class BookingService {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("[A-Za-z0-9_-]{1,100}");

    private final PatientDirectory patients;
    private final DoctorDirectory doctors;
    private final AppointmentWriter writer;
    private final AppointmentRepository appointments;
    private final BookingRules rules;

    public BookingService(PatientDirectory patients, DoctorDirectory doctors, AppointmentWriter writer,
                          AppointmentRepository appointments, BookingRules rules) {
        this.patients = patients;
        this.doctors = doctors;
        this.writer = writer;
        this.appointments = appointments;
        this.rules = rules;
    }

    public BookingResult book(CurrentUser user, BookAppointmentRequest request, String idempotencyKey) {
        if (idempotencyKey != null && !IDEMPOTENCY_KEY.matcher(idempotencyKey).matches()) {
            throw new BadRequestException("Idempotency-Key must be 1-100 characters: letters, digits, '-' or '_'");
        }
        String requestHash = RequestHasher.hash(request);
        if (idempotencyKey != null) {
            var previous = writer.findPrevious(idempotencyKey, user.userId(), requestHash);   // a retry?
            if (previous.isPresent()) {
                return previous.get();
            }
        }

        PatientSummary patient = resolvePatient(user, request.patientId());
        rules.checkBookable(request.slotStart());
        DoctorSummary doctor = doctors.byId(request.doctorId());
        LocalDateTime end = validatedSlotEnd(request.doctorId(), request.slotStart());

        Appointment appointment = Appointment.book(patient.id(), patient.userId(), doctor.id(), doctor.userId(),
                request.slotStart(), end, request.reason());
        try {
            return new BookingResult.Created(writer.insertBooking(appointment, idempotencyKey, user.userId(), requestHash));
        } catch (DuplicateIdempotencyKeyException raceLost) {
            // A retry with the same key committed while we were working: return ITS result.
            return writer.findPrevious(idempotencyKey, user.userId(), requestHash)
                    .orElseThrow(() -> new ConflictException("IDEMPOTENCY_KEY_IN_PROGRESS",
                            "A request with this Idempotency-Key is still being processed"));
        }
    }

    public AppointmentResponse reschedule(CurrentUser user, Long appointmentId, RescheduleRequest request) {
        Appointment current = appointments.findById(appointmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment " + appointmentId + " not found"));
        AppointmentAccess.checkCanCancel(user, current);
        if (!current.getStatus().isOpen()) {
            throw new InvalidStatusTransitionException(current.getStatus(), AppointmentStatus.CANCELLED);
        }
        if (!user.isAdmin()) {
            rules.checkPatientMayStillChange(current.getSlotStart());
        }
        rules.checkBookable(request.newSlotStart());
        LocalDateTime end = validatedSlotEnd(current.getDoctorId(), request.newSlotStart());
        return writer.reschedule(appointmentId, current.getVersion(), request.newSlotStart(), end);
    }

    /** PATIENT: always themself. ADMIN: must say for whom. DOCTOR: may not book. */
    private PatientSummary resolvePatient(CurrentUser user, Long requestedPatientId) {
        if (user.isAdmin()) {
            if (requestedPatientId == null) {
                throw new BadRequestException("patientId is required when an admin books an appointment");
            }
            return patients.byId(requestedPatientId);
        }
        if (user.hasRole("PATIENT")) {
            PatientSummary me = patients.me();
            if (requestedPatientId != null && !requestedPatientId.equals(me.id())) {
                throw new AccessDeniedException("Patients can only book for themselves");
            }
            return me;
        }
        throw new AccessDeniedException("Only patients and admins can book appointments");
    }

    /** Rule 3 (working hours, leave, real slot boundary) is decided by doctor-service. */
    private LocalDateTime validatedSlotEnd(Long doctorId, LocalDateTime start) {
        SlotValidation validation = doctors.validateSlot(doctorId, start);
        if (!validation.valid()) {
            throw new BusinessRuleException("SLOT_NOT_AVAILABLE",
                    "Doctor " + doctorId + " has no bookable slot at " + start + " (" + validation.reason() + ")");
        }
        return validation.end();
    }
}
