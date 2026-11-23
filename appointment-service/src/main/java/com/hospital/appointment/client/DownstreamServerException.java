package com.hospital.appointment.client;

/** The other service answered with a 5xx: it is in trouble. Retried, and counted by the circuit breaker. */
public class DownstreamServerException extends RuntimeException {

    public DownstreamServerException(String message) {
        super(message);
    }
}
