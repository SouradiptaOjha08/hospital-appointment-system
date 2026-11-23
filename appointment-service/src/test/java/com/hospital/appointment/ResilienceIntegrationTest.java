package com.hospital.appointment;

import com.hospital.appointment.client.DownstreamClientException;
import com.hospital.appointment.client.DownstreamNotFoundException;
import com.hospital.appointment.client.DownstreamServerException;
import com.hospital.appointment.client.SlotValidation;
import com.hospital.appointment.support.AbstractAppointmentIT;
import feign.Request;
import feign.RetryableException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static com.hospital.appointment.support.TestJwt.user;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Retry, circuit breaker and fallback around the Feign clients (config in application.yml). */
class ResilienceIntegrationTest extends AbstractAppointmentIT {

    @Test
    void transientServerErrorIsRetriedOnceAndTheBookingSucceeds() throws Exception {
        LocalDateTime start = inTwoDays(10, 0);
        // doXxx().when(mock) form: re-stubbing must not invoke the base class's default answer
        doThrow(new DownstreamServerException("HTTP 503"))
                .doReturn(new SlotValidation(1L, start, start.plusMinutes(30), true, null))
                .when(doctorClient).validateSlot(anyLong(), any());

        book(PRIYA, "PATIENT", 1, start).andExpect(status().isCreated());

        verify(doctorClient, times(2)).validateSlot(eq(1L), eq(start));
    }

    @Test
    void timeoutsAndConnectionErrorsBecome503WithRetryAfter() throws Exception {
        doThrow(new RetryableException(-1, "Read timed out", Request.HttpMethod.GET, (Long) null,
                Request.create(Request.HttpMethod.GET, "http://doctor", Map.of(), null, StandardCharsets.UTF_8, null)))
                .when(doctorClient).validateSlot(anyLong(), any());

        book(PRIYA, "PATIENT", 1, inTwoDays(10, 0))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "10"))
                .andExpect(jsonPath("$.service").value("doctor-service"));

        verify(doctorClient, times(2)).validateSlot(anyLong(), any());                // 1 call + 1 retry
        assertThat(appointmentRepository.count()).isZero();
    }

    @Test
    void clientErrorsAreNeitherRetriedNorCountedAsFailures() throws Exception {
        for (int i = 0; i < 6; i++) {
            book(PRIYA, "PATIENT", UNKNOWN_DOCTOR, inTwoDays(10, 0)).andExpect(status().isNotFound());
        }

        verify(doctorClient, times(6)).byId(UNKNOWN_DOCTOR);                           // no retries
        CircuitBreaker breaker = circuitBreakers.circuitBreaker("doctorService");
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
    }

    /**
     * ONE breaker per downstream service, so successful byId() calls count in its window too:
     * <pre>
     *  request 1: byId OK | validate FAIL | retry: validate FAIL
     *  request 2: byId OK | validate FAIL  -> 5 calls, 3 failed = 60% >= 50% -> OPEN
     *             retry: refused (CallNotPermittedException is not retried) -> 503
     *  request 3: byId refused at once -> 503, doctor-service not called at all
     * </pre>
     */
    @Test
    void circuitOpensAfterRepeatedFailuresAndThenFailsFastWithoutCallingDoctorService() throws Exception {
        doThrow(new DownstreamServerException("HTTP 500")).when(doctorClient).validateSlot(anyLong(), any());
        CircuitBreaker breaker = circuitBreakers.circuitBreaker("doctorService");

        book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isServiceUnavailable());
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);    // 3 calls < minimum 5
        book(PRIYA, "PATIENT", 1, inTwoDays(10, 0)).andExpect(status().isServiceUnavailable());
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(breaker.getMetrics().getFailureRate()).isEqualTo(60f);

        book(PRIYA, "PATIENT", 1, inTwoDays(10, 0))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("doctor-service is unavailable, please try again later"));

        verify(doctorClient, times(2)).byId(anyLong());           // the 3rd request never reached the client
        verify(doctorClient, times(3)).validateSlot(anyLong(), any());
        assertThat(breaker.getMetrics().getNumberOfNotPermittedCalls()).isEqualTo(2);
        // patient-service has its own breaker and is unaffected
        assertThat(circuitBreakers.circuitBreaker("patientService").getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(appointmentRepository.count()).isZero();
    }

    @Test
    void patientServiceDownGives503() throws Exception {
        doThrow(new DownstreamServerException("HTTP 502")).when(patientClient).me();

        book(PRIYA, "PATIENT", 1, inTwoDays(10, 0))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.service").value("patient-service"));
    }

    @Test
    void patientServiceRefusingUsIsForbiddenNotUnavailable() throws Exception {
        doThrow(new DownstreamClientException(403, "no")).when(patientClient).byId(anyLong());
        book(ADMIN, "ADMIN", 1, inTwoDays(10, 0), 60L, null).andExpect(status().isForbidden());

        doThrow(new DownstreamClientException(400, "bad")).when(patientClient).byId(anyLong());
        book(ADMIN, "ADMIN", 1, inTwoDays(10, 0), 60L, null).andExpect(status().isBadGateway());
    }

    @Test
    void unknownDoctorInAvailabilityIs404() throws Exception {
        doThrow(new DownstreamNotFoundException("gone")).when(doctorClient).slots(anyLong(), any());
        mockMvc.perform(get("/api/appointments/availability").param("doctorId", "7")
                        .param("date", inTwoDays(10, 0).toLocalDate().toString())
                        .with(user(PRIYA, "PATIENT")))
                .andExpect(status().isNotFound());
    }
}
