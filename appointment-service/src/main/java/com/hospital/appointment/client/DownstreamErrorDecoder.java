package com.hospital.appointment.client;

import feign.Response;
import feign.codec.ErrorDecoder;

/**
 * Turns non-2xx responses into exceptions that tell Resilience4j what to do:
 * 404 / other 4xx -> client errors (do not retry, do not open the circuit),
 * 5xx -> server errors (retry, count towards opening the circuit).
 * Network problems (connection refused, read timeout) arrive as feign.RetryableException.
 */
public class DownstreamErrorDecoder implements ErrorDecoder {

    @Override
    public Exception decode(String methodKey, Response response) {
        int status = response.status();
        String message = methodKey + " returned HTTP " + status;
        if (status == 404) {
            return new DownstreamNotFoundException(message);
        }
        if (status >= 400 && status < 500) {
            return new DownstreamClientException(status, message);
        }
        return new DownstreamServerException(message);
    }
}
