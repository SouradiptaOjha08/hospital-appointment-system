package com.hospital.appointment.client;

/** The other service answered 404. */
public class DownstreamNotFoundException extends DownstreamClientException {

    public DownstreamNotFoundException(String message) {
        super(404, message);
    }
}
