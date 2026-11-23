package com.hospital.appointment.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import com.hospital.appointment.dto.AppointmentResponse;
import com.hospital.appointment.dto.AvailabilityResponse;
import com.hospital.appointment.dto.BookAppointmentRequest;
import com.hospital.appointment.dto.BookingResult;
import com.hospital.appointment.dto.CancelRequest;
import com.hospital.appointment.dto.RescheduleRequest;
import com.hospital.appointment.dto.StatusChangeRequest;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.security.CurrentUser;
import com.hospital.appointment.service.AppointmentService;
import com.hospital.appointment.service.BookingService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/appointments")
@Tag(name = "Appointments", description = "Book, list, cancel, reschedule, change status, availability")
public class AppointmentController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";
    static final String REPLAYED = "Idempotent-Replayed";

    private final BookingService bookingService;
    private final AppointmentService appointmentService;

    public AppointmentController(BookingService bookingService, AppointmentService appointmentService) {
        this.bookingService = bookingService;
        this.appointmentService = appointmentService;
    }

    /**
     * Book. Send a unique Idempotency-Key (e.g. a UUID) so a retry after a network error cannot
     * create a second booking: the retry gets the original result, marked Idempotent-Replayed: true.
     */
    @PostMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'ADMIN')")
    @Operation(summary = "Book an appointment", description = """
            Send a unique Idempotency-Key (e.g. a UUID) so a retry cannot create a second booking.
            Errors carry a machine-readable `code`:
            409 SLOT_ALREADY_BOOKED, PATIENT_HAS_OVERLAPPING_APPOINTMENT;
            422 SLOT_IN_PAST, SLOT_TOO_FAR_AHEAD, SLOT_NOT_AVAILABLE, PATIENT_PROFILE_REQUIRED, IDEMPOTENCY_KEY_REUSED;
            503 when patient-service or doctor-service is unavailable (see Retry-After).""")
    public ResponseEntity<AppointmentResponse> book(@Valid @RequestBody BookAppointmentRequest request,
                                                    @RequestHeader(name = IDEMPOTENCY_KEY, required = false)
                                                    String idempotencyKey) {
        BookingResult result = bookingService.book(CurrentUser.get(), request, idempotencyKey);
        URI location = URI.create("/api/appointments/" + result.appointment().id());
        // Pattern matching over a sealed type: no default branch, the compiler checks completeness.
        return switch (result) {
            case BookingResult.Created(AppointmentResponse created) -> ResponseEntity.created(location).body(created);
            case BookingResult.Replayed(AppointmentResponse earlier) ->
                    ResponseEntity.created(location).header(REPLAYED, "true").body(earlier);
        };
    }

    /** e.g. ?status=BOOKED&status=CONFIRMED&from=2026-12-01&to=2026-12-07&sort=slotStart,desc */
    @GetMapping
    public Page<AppointmentResponse> search(@RequestParam(required = false) Long doctorId,
                                            @RequestParam(required = false) Long patientId,
                                            @RequestParam(name = "status", required = false)
                                            List<AppointmentStatus> statuses,
                                            @RequestParam(required = false)
                                            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                            @RequestParam(required = false)
                                            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                            @PageableDefault(size = 20, sort = "slotStart") Pageable pageable) {
        return appointmentService.search(CurrentUser.get(), doctorId, patientId, statuses, from, to, pageable);
    }

    /** Bookable slots of a doctor on a date (schedule minus bookings minus past). */
    @GetMapping("/availability")
    public AvailabilityResponse availability(@RequestParam Long doctorId,
                                             @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                                             LocalDate date) {
        return appointmentService.availability(doctorId, date);
    }

    @GetMapping("/{id}")
    public AppointmentResponse get(@PathVariable Long id) {
        return appointmentService.get(CurrentUser.get(), id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyRole('PATIENT', 'ADMIN')")
    public AppointmentResponse cancel(@PathVariable Long id, @Valid @RequestBody(required = false) CancelRequest request) {
        return appointmentService.cancel(CurrentUser.get(), id, request == null ? null : request.reason());
    }

    @PostMapping("/{id}/reschedule")
    @PreAuthorize("hasAnyRole('PATIENT', 'ADMIN')")
    public AppointmentResponse reschedule(@PathVariable Long id, @Valid @RequestBody RescheduleRequest request) {
        return bookingService.reschedule(CurrentUser.get(), id, request);
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public AppointmentResponse changeStatus(@PathVariable Long id, @Valid @RequestBody StatusChangeRequest request) {
        return appointmentService.changeStatus(CurrentUser.get(), id, request.status());
    }
}
