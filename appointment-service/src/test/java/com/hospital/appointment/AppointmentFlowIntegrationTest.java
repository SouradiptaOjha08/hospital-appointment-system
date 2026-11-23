package com.hospital.appointment;

import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.support.AbstractAppointmentIT;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static com.hospital.appointment.support.TestJwt.user;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The ten business rules of the spec, through the HTTP API. */
class AppointmentFlowIntegrationTest extends AbstractAppointmentIT {

    @Nested
    class Booking {

        @Test
        void patientBooksAValidSlot() throws Exception {
            LocalDateTime start = inTwoDays(10, 0);

            book(PRIYA, "PATIENT", 1, start)
                    .andExpect(status().isCreated())
                    .andExpect(header().exists("Location"))
                    .andExpect(header().doesNotExist("Idempotent-Replayed"))
                    .andExpect(jsonPath("$.status").value("BOOKED"))
                    .andExpect(jsonPath("$.patientId").value(20))
                    .andExpect(jsonPath("$.slotEnd").value(start.plusMinutes(30) + ":00"))
                    .andExpect(jsonPath("$.version").value(0));

            Appointment saved = appointmentRepository.findAll().getFirst();
            assertThat(saved.getDoctorUserId()).isEqualTo(DR_MEHTA_USER);
            assertThat(saved.getCreatedBy()).isEqualTo(String.valueOf(PRIYA));   // rule 9: auditing
        }

        @Test
        void rule3TimeWindowAndRealSlot() throws Exception {
            book(PRIYA, "PATIENT", 1, LocalDateTime.now(HOSPITAL).minusHours(1).withMinute(0).withSecond(0).withNano(0))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SLOT_IN_PAST"));
            book(PRIYA, "PATIENT", 1, LocalDate.now(HOSPITAL).plusDays(31).atTime(10, 0))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SLOT_TOO_FAR_AHEAD"));
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 10))                          // not a slot boundary
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("SLOT_NOT_AVAILABLE"))
                    .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("NOT_A_SLOT_START")));
            book(PRIYA, "PATIENT", UNKNOWN_DOCTOR, inTwoDays(10, 0)).andExpect(status().isNotFound());
        }

        @Test
        void pastSlotIsRejectedBeforeAnyRemoteCallToDoctorService() throws Exception {
            book(PRIYA, "PATIENT", 1, LocalDateTime.now(HOSPITAL).minusDays(1).withMinute(0).withSecond(0).withNano(0))
                    .andExpect(status().isUnprocessableEntity());
            verify(doctorClient, never()).validateSlot(anyLong(), any());
        }

        @Test
        void rule10WhoMayBookForWhom() throws Exception {
            book(DR_MEHTA_USER, "DOCTOR", 1, inTwoDays(10, 0)).andExpect(status().isForbidden());
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), 60L, null).andExpect(status().isForbidden());
            book(NO_PROFILE, "PATIENT", 1, inTwoDays(10, 0))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("PATIENT_PROFILE_REQUIRED"));
            book(ADMIN, "ADMIN", 1, inTwoDays(10, 0)).andExpect(status().isBadRequest());
            book(ADMIN, "ADMIN", 1, inTwoDays(10, 0), 61L, null).andExpect(status().isNotFound());
            book(ADMIN, "ADMIN", 1, inTwoDays(10, 0), 60L, null)
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.patientId").value(60));
        }

        @Test
        void rule1SameSlotCannotBeBookedTwice() throws Exception {
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isCreated());

            book(RAHUL, "PATIENT", 1, inTwoDays(10, 0))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SLOT_ALREADY_BOOKED"));
        }

        @Test
        void rule2PatientCannotBeInTwoPlacesAtOnce() throws Exception {
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isCreated());

            book(PRIYA, "PATIENT", 2, inTwoDays(10, 0))                           // another doctor, same time
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("PATIENT_HAS_OVERLAPPING_APPOINTMENT"));
            book(PRIYA, "PATIENT", 2, inTwoDays(10, 30)).andExpect(status().isCreated());   // back-to-back is fine
        }

        @Test
        void invalidBodyIsRejected() throws Exception {
            mockMvc.perform(post("/api/appointments").with(user(PRIYA, "PATIENT"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"slotStart\":\"not-a-date\"}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(post("/api/appointments").with(user(PRIYA, "PATIENT"))
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.length()").value(2));
        }
    }

    @Nested
    class Idempotency {

        @Test
        void rule7RetryWithSameKeyReturnsTheOriginalBooking() throws Exception {
            long first = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "key-123").andExpect(status().isCreated()));

            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "key-123")
                    .andExpect(status().isCreated())
                    .andExpect(header().string("Idempotent-Replayed", "true"))
                    .andExpect(jsonPath("$.id").value(first));

            assertThat(appointmentRepository.count()).isEqualTo(1);
        }

        @Test
        void sameKeyWithDifferentBodyIsRejected() throws Exception {
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "key-123").andExpect(status().isCreated());

            book(PRIYA, "PATIENT", 1, inTwoDays(11, 0), null, "key-123")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
        }

        @Test
        void keysArePerUserSoAnotherUserCannotReplayYourBooking() throws Exception {
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "shared-key").andExpect(status().isCreated());

            // Rahul's request with the same key is a NEW request for him: here it hits the taken slot
            book(RAHUL, "PATIENT", 1, inTwoDays(10, 0), null, "shared-key")
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SLOT_ALREADY_BOOKED"));
        }

        @Test
        void failedRequestDoesNotBurnTheKey() throws Exception {
            book(RAHUL, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isCreated());
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "k1").andExpect(status().isConflict());

            // the failed attempt rolled back its key, so it can be used for a corrected request
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "k1").andExpect(status().isConflict());
            assertThat(idempotencyRepository.count()).isZero();
        }

        @Test
        void malformedKeyIsBadRequest() throws Exception {
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0), null, "spaces are not allowed")
                    .andExpect(status().isBadRequest());
        }
    }

    @Nested
    class Cancelling {

        @Test
        void rule5PatientCancelsInTimeAndTheSlotBecomesFreeAgain() throws Exception {
            long id = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)));

            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(PRIYA, "PATIENT"))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Feeling better\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CANCELLED"))
                    .andExpect(jsonPath("$.cancellationReason").value("Feeling better"))
                    .andExpect(jsonPath("$.version").value(1));

            // the unique index ignores the cancelled row (active_slot = NULL), so Rahul can book it
            book(RAHUL, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isCreated());
            // ... and even after HIS cancellation, a third booking of that slot still works
            long rahuls = appointmentRepository.findAll().stream()
                    .filter(a -> a.getStatus() == AppointmentStatus.BOOKED).findFirst().orElseThrow().getId();
            mockMvc.perform(post("/api/appointments/" + rahuls + "/cancel").with(user(RAHUL, "PATIENT")))
                    .andExpect(status().isOk());
            book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isCreated());
        }

        @Test
        void rule5PatientCannotCancelWithinTwoHoursButAdminCan() throws Exception {
            long id = id(book(PRIYA, "PATIENT", 1, withinTwoHours()).andExpect(status().isCreated()));

            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(PRIYA, "PATIENT")))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("CANCELLATION_WINDOW_PASSED"));
            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(ADMIN, "ADMIN")))
                    .andExpect(status().isOk());
        }

        @Test
        void onlyThePatientOrAnAdminCanCancelAndOnlyOnce() throws Exception {
            long id = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)));

            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(RAHUL, "PATIENT")))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(DR_MEHTA_USER, "DOCTOR")))
                    .andExpect(status().isForbidden());
            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(ADMIN, "ADMIN")))
                    .andExpect(status().isOk());
            mockMvc.perform(post("/api/appointments/" + id + "/cancel").with(user(ADMIN, "ADMIN")))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
            mockMvc.perform(post("/api/appointments/424242/cancel").with(user(ADMIN, "ADMIN")))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    class Rescheduling {

        @Test
        void rule6RescheduleCancelsTheOldAndBooksTheNewSlot() throws Exception {
            long oldId = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)));

            mockMvc.perform(post("/api/appointments/" + oldId + "/reschedule").with(user(PRIYA, "PATIENT"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"newSlotStart\":\"" + inTwoDays(11, 0) + "\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("BOOKED"))
                    .andExpect(jsonPath("$.rescheduledFromId").value(oldId))
                    .andExpect(jsonPath("$.slotStart").value(inTwoDays(11, 0) + ":00"));

            assertThat(appointmentRepository.findById(oldId).orElseThrow().getStatus())
                    .isEqualTo(AppointmentStatus.CANCELLED);
        }

        @Test
        void rule6IfTheNewSlotIsTakenNothingChanges() throws Exception {
            long priyas = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)));
            book(RAHUL, "PATIENT", 1, inTwoDays(11, 0)).andExpect(status().isCreated());

            mockMvc.perform(post("/api/appointments/" + priyas + "/reschedule").with(user(PRIYA, "PATIENT"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"newSlotStart\":\"" + inTwoDays(11, 0) + "\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("SLOT_ALREADY_BOOKED"));

            // atomic: the cancellation of the old appointment was rolled back too
            Appointment old = appointmentRepository.findById(priyas).orElseThrow();
            assertThat(old.getStatus()).isEqualTo(AppointmentStatus.BOOKED);
            assertThat(old.getVersion()).isZero();
            assertThat(appointmentRepository.count()).isEqualTo(2);
        }

        @Test
        void rescheduleFollowsTheCancellationRules() throws Exception {
            long soon = id(book(PRIYA, "PATIENT", 1, withinTwoHours()));
            mockMvc.perform(post("/api/appointments/" + soon + "/reschedule").with(user(PRIYA, "PATIENT"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"newSlotStart\":\"" + inTwoDays(11, 0) + "\"}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("CANCELLATION_WINDOW_PASSED"));

            mockMvc.perform(post("/api/appointments/" + soon + "/cancel").with(user(ADMIN, "ADMIN")));
            mockMvc.perform(post("/api/appointments/" + soon + "/reschedule").with(user(ADMIN, "ADMIN"))
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"newSlotStart\":\"" + inTwoDays(11, 0) + "\"}"))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
        }
    }

    @Nested
    class StatusLifecycle {

        @Test
        void rule4And10DoctorConfirmsOwnAppointment() throws Exception {
            long id = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)));

            changeStatus(id, DR_IYER_USER, "DOCTOR", "CONFIRMED").andExpect(status().isForbidden());   // not his
            changeStatus(id, PRIYA, "PATIENT", "CONFIRMED").andExpect(status().isForbidden());
            changeStatus(id, DR_MEHTA_USER, "DOCTOR", "CONFIRMED")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("CONFIRMED"));
            changeStatus(id, DR_MEHTA_USER, "DOCTOR", "COMPLETED")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("APPOINTMENT_NOT_STARTED"));
            changeStatus(id, ADMIN, "ADMIN", "CANCELLED")
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.code").value("UNSUPPORTED_STATUS_CHANGE"));
        }

        @Test
        void rule4PastAppointmentsAreCompletedOrNoShowOnlyFromConfirmed() throws Exception {
            LocalDateTime yesterday = LocalDate.now(HOSPITAL).minusDays(1).atTime(10, 0);
            Appointment past = appointmentRepository.save(
                    Appointment.book(20L, PRIYA, 1L, DR_MEHTA_USER, yesterday, yesterday.plusMinutes(30), "x"));
            Appointment past2 = appointmentRepository.save(
                    Appointment.book(20L, PRIYA, 1L, DR_MEHTA_USER, yesterday.plusHours(1),
                            yesterday.plusHours(1).plusMinutes(30), "x"));

            changeStatus(past.getId(), DR_MEHTA_USER, "DOCTOR", "NO_SHOW")              // BOOKED -> NO_SHOW not allowed
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value("INVALID_STATUS_TRANSITION"));
            changeStatus(past.getId(), DR_MEHTA_USER, "DOCTOR", "CONFIRMED").andExpect(status().isOk());
            changeStatus(past.getId(), DR_MEHTA_USER, "DOCTOR", "COMPLETED")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("COMPLETED"));
            changeStatus(past.getId(), ADMIN, "ADMIN", "CONFIRMED").andExpect(status().isConflict());   // final

            changeStatus(past2.getId(), ADMIN, "ADMIN", "CONFIRMED").andExpect(status().isOk());
            changeStatus(past2.getId(), ADMIN, "ADMIN", "NO_SHOW").andExpect(jsonPath("$.status").value("NO_SHOW"));
        }

        private org.springframework.test.web.servlet.ResultActions changeStatus(long id, long userId, String role,
                                                                                String target) throws Exception {
            return mockMvc.perform(patch("/api/appointments/" + id + "/status").with(user(userId, role))
                    .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + target + "\"}"));
        }
    }

    @Nested
    class ReadingAndListing {

        @Test
        void rule10WhoCanSeeAnAppointment() throws Exception {
            long id = id(book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)));

            mockMvc.perform(get("/api/appointments/" + id).with(user(PRIYA, "PATIENT"))).andExpect(status().isOk());
            mockMvc.perform(get("/api/appointments/" + id).with(user(DR_MEHTA_USER, "DOCTOR"))).andExpect(status().isOk());
            mockMvc.perform(get("/api/appointments/" + id).with(user(ADMIN, "ADMIN"))).andExpect(status().isOk());
            mockMvc.perform(get("/api/appointments/" + id).with(user(RAHUL, "PATIENT"))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/appointments/" + id).with(user(DR_IYER_USER, "DOCTOR"))).andExpect(status().isForbidden());
            mockMvc.perform(get("/api/appointments/" + id)).andExpect(status().isUnauthorized());
        }

        @Test
        void rule8ListsArePagedFilteredAndScopedToTheCaller() throws Exception {
            book(PRIYA, "PATIENT", 1, inTwoDays(9, 0));
            book(PRIYA, "PATIENT", 2, inTwoDays(11, 0));
            long rahulTomorrowish = id(book(RAHUL, "PATIENT", 1, inTwoDays(10, 0)));
            book(RAHUL, "PATIENT", 1, LocalDate.now(HOSPITAL).plusDays(5).atTime(9, 0));
            mockMvc.perform(post("/api/appointments/" + rahulTomorrowish + "/cancel").with(user(RAHUL, "PATIENT")));

            // a patient only ever sees their own, even when asking for someone else's patientId
            mockMvc.perform(get("/api/appointments").param("patientId", "60").with(user(PRIYA, "PATIENT")))
                    .andExpect(jsonPath("$.page.totalElements").value(0));
            mockMvc.perform(get("/api/appointments").with(user(PRIYA, "PATIENT")))
                    .andExpect(jsonPath("$.page.totalElements").value(2))
                    .andExpect(jsonPath("$.content[0].slotStart").value(inTwoDays(9, 0) + ":00"));   // sorted

            // the doctor sees only their own schedule (doctor 1 = user 4)
            mockMvc.perform(get("/api/appointments").with(user(DR_MEHTA_USER, "DOCTOR")))
                    .andExpect(jsonPath("$.page.totalElements").value(3));

            // admin filters: status (repeatable), date range, doctor, paging, sorting
            String inTwoDays = LocalDate.now(HOSPITAL).plusDays(2).toString();
            mockMvc.perform(get("/api/appointments").param("status", "BOOKED").param("from", inTwoDays)
                            .param("to", inTwoDays).with(user(ADMIN, "ADMIN")))
                    .andExpect(jsonPath("$.page.totalElements").value(2));
            mockMvc.perform(get("/api/appointments").param("status", "BOOKED", "CANCELLED").param("doctorId", "1")
                            .param("size", "2").param("sort", "slotStart,desc").with(user(ADMIN, "ADMIN")))
                    .andExpect(jsonPath("$.page.totalElements").value(3))
                    .andExpect(jsonPath("$.page.totalPages").value(2))
                    .andExpect(jsonPath("$.content", hasSize(2)));
            mockMvc.perform(get("/api/appointments").param("from", "2026-12-10").param("to", "2026-12-01")
                            .with(user(ADMIN, "ADMIN")))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(get("/api/appointments").param("status", "LOST").with(user(ADMIN, "ADMIN")))
                    .andExpect(status().isBadRequest());
        }

        @Test
        void availabilitySubtractsTakenSlots() throws Exception {
            LocalDate day = LocalDate.now(HOSPITAL).plusDays(3);
            book(PRIYA, "PATIENT", 1, day.atTime(10, 0)).andExpect(status().isCreated());

            mockMvc.perform(get("/api/appointments/availability").param("doctorId", "1").param("date", day.toString())
                            .with(user(RAHUL, "PATIENT")))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available", hasSize(5)))                  // 6 schedule slots - 1 taken
                    .andExpect(jsonPath("$.available[?(@.start == '" + day.atTime(10, 0) + ":00')]").isEmpty());
        }
    }
}
