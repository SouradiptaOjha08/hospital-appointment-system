package com.hospital.appointment.client;

/**
 * A dependency is down, too slow, or its circuit is open. Mapped to HTTP 503 + Retry-After:
 * the client may try again later; nothing was changed.
 */
public class DownstreamUnavailableException extends RuntimeException {

    private final String service;

    public DownstreamUnavailableException(String service, Throwable cause) {
        super(service + " is unavailable, please try again later", cause);
        this.service = service;
    }

    public String service() {
        return service;
    }
}
