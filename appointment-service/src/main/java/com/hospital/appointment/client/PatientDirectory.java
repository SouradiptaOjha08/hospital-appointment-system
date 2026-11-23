package com.hospital.appointment.client;

import com.hospital.appointment.exception.BusinessRuleException;
import com.hospital.appointment.exception.ResourceNotFoundException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.stereotype.Component;

/**
 * Resilient wrapper around {@link PatientClient}. Aspect order (Resilience4j default):
 * Retry( CircuitBreaker( call ) ). The fallback sits on @Retry, the OUTER layer, so it runs only
 * after the retries are used up, or at once when the circuit is open (CallNotPermittedException is
 * not retried). A fallback on @CircuitBreaker would replace the first failure before Retry saw it.
 */
@Component
public class PatientDirectory {

    static final String NAME = "patientService";

    private final PatientClient client;

    public PatientDirectory(PatientClient client) {
        this.client = client;
    }

    /** The calling patient's own profile. */
    @Retry(name = NAME, fallbackMethod = "meFallback")
    @CircuitBreaker(name = NAME)
    public PatientSummary me() {
        return client.me();
    }

    @Retry(name = NAME, fallbackMethod = "byIdFallback")
    @CircuitBreaker(name = NAME)
    public PatientSummary byId(Long patientId) {
        return client.byId(patientId);
    }

    PatientSummary meFallback(Throwable t) {
        if (t instanceof DownstreamNotFoundException) {
            throw new BusinessRuleException("PATIENT_PROFILE_REQUIRED",
                    "Create your patient profile (POST /api/patients/me) before booking");
        }
        throw translate(t);
    }

    PatientSummary byIdFallback(Long patientId, Throwable t) {
        if (t instanceof DownstreamNotFoundException) {
            throw new ResourceNotFoundException("Patient " + patientId + " not found");
        }
        throw translate(t);
    }

    /**
     * 4xx from the other service: our request was wrong or not allowed, so report it as such.
     * Anything else (5xx, timeout, connection refused, circuit open): the dependency is unavailable.
     */
    static RuntimeException translate(Throwable t, String service) {
        if (t instanceof DownstreamClientException clientError) {
            return clientError;
        }
        return new DownstreamUnavailableException(service, t);
    }

    private static RuntimeException translate(Throwable t) {
        return translate(t, "patient-service");
    }
}
