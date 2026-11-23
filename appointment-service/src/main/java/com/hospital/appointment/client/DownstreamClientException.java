package com.hospital.appointment.client;

/**
 * The other service answered with a 4xx: OUR request was wrong (or not allowed). Retrying would
 * give the same answer, so it is neither retried nor counted as a failure by the circuit breaker.
 */
public class DownstreamClientException extends RuntimeException {

    private final int status;

    public DownstreamClientException(int status, String message) {
        super(message);
        this.status = status;
    }

    public int status() {
        return status;
    }
}
