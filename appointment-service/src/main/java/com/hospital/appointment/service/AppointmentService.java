package com.hospital.appointment.service;

import com.hospital.appointment.client.DaySlots;
import com.hospital.appointment.client.DoctorDirectory;
import com.hospital.appointment.dto.AppointmentResponse;
import com.hospital.appointment.dto.AvailabilityResponse;
import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.exception.BadRequestException;
import com.hospital.appointment.exception.BusinessRuleException;
import com.hospital.appointment.exception.ResourceNotFoundException;
import com.hospital.appointment.repository.AppointmentRepository;
import com.hospital.appointment.repository.AppointmentSpecifications;
import com.hospital.appointment.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Reading, listing, cancelling and status changes. Booking/rescheduling live in {@link BookingService}. */
@Service
public class AppointmentService {

    private final AppointmentRepository appointments;
    private final DoctorDirectory doctors;
    private final BookingRules rules;

    public AppointmentService(AppointmentRepository appointments, DoctorDirectory doctors, BookingRules rules) {
        this.appointments = appointments;
        this.doctors = doctors;
        this.rules = rules;
    }

    @Transactional(readOnly = true)
    public AppointmentResponse get(CurrentUser user, Long id) {
        Appointment appointment = find(id);
        AppointmentAccess.checkCanView(user, appointment);
        return AppointmentResponse.from(appointment);
    }

    /**
     * Rule 8: paging, sorting, filters. Rule 10: a PATIENT only ever sees their own appointments and
     * a DOCTOR only their own schedule, whatever filters they send. Only an ADMIN can filter freely.
     * {@code from}/{@code to} are inclusive dates.
     */
    @Transactional(readOnly = true)
    public Page<AppointmentResponse> search(CurrentUser user, Long doctorId, Long patientId,
                                            List<AppointmentStatus> statuses, LocalDate from, LocalDate to,
                                            Pageable pageable) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException("'from' must not be after 'to'");
        }
        Specification<Appointment> scope;
        if (user.isAdmin()) {
            scope = null;
        } else if (user.hasRole("DOCTOR")) {
            scope = AppointmentSpecifications.doctorUser(user.userId());
        } else {
            scope = AppointmentSpecifications.patientUser(user.userId());
        }
        Specification<Appointment> spec = Specification.allOf(
                scope,
                AppointmentSpecifications.doctor(doctorId),
                AppointmentSpecifications.patient(patientId),
                AppointmentSpecifications.statusIn(statuses),
                AppointmentSpecifications.startsFrom(from == null ? null : from.atStartOfDay()),
                AppointmentSpecifications.startsBefore(to == null ? null : to.plusDays(1).atStartOfDay()));
        return appointments.findAll(spec, pageable).map(AppointmentResponse::from);
    }

    /** Rule 5: the patient up to 2 hours before the slot; an admin at any time. */
    @Transactional
    public AppointmentResponse cancel(CurrentUser user, Long id, String reason) {
        Appointment appointment = find(id);
        AppointmentAccess.checkCanCancel(user, appointment);
        if (!user.isAdmin()) {
            rules.checkPatientMayStillChange(appointment.getSlotStart());
        }
        appointment.cancel(reason);
        return AppointmentResponse.from(appointments.saveAndFlush(appointment));   // @Version checked here
    }

    /** Rule 4 + 10: the appointment's doctor (or an admin) confirms it, or marks it COMPLETED / NO_SHOW. */
    @Transactional
    public AppointmentResponse changeStatus(CurrentUser user, Long id, AppointmentStatus target) {
        if (target == AppointmentStatus.CANCELLED || target == AppointmentStatus.BOOKED) {
            throw new BusinessRuleException("UNSUPPORTED_STATUS_CHANGE",
                    "Use POST /api/appointments/{id}/cancel to cancel; BOOKED cannot be set directly");
        }
        Appointment appointment = find(id);
        AppointmentAccess.checkCanChangeStatus(user, appointment);
        if (target == AppointmentStatus.COMPLETED || target == AppointmentStatus.NO_SHOW) {
            rules.checkHasStarted(appointment.getSlotStart());
        }
        appointment.transitionTo(target);
        return AppointmentResponse.from(appointments.saveAndFlush(appointment));
    }

    /** Slots a patient can book now: the doctor's schedule slots minus taken ones and past ones. */
    public AvailabilityResponse availability(Long doctorId, LocalDate date) {
        DaySlots day = doctors.slots(doctorId, date);                          // remote, no transaction open
        Set<LocalDateTime> taken = new HashSet<>(appointments.findTakenSlotStarts(
                doctorId, date.atStartOfDay(), date.plusDays(1).atStartOfDay()));
        LocalDateTime now = rules.now();
        LocalDateTime horizon = now.plus(BookingRules.BOOKING_HORIZON);
        List<AvailabilityResponse.Slot> available = day.slots().stream()
                .filter(s -> s.start().isAfter(now) && !s.start().isAfter(horizon))
                .filter(s -> !taken.contains(s.start()))
                .map(s -> new AvailabilityResponse.Slot(s.start(), s.end()))
                .toList();
        return new AvailabilityResponse(doctorId, date, day.doctorActive(), day.onLeave(), available);
    }

    private Appointment find(Long id) {
        return appointments.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Appointment " + id + " not found"));
    }
}
