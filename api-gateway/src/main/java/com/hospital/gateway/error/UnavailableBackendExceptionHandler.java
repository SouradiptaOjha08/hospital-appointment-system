package com.hospital.gateway.error;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.gateway.filter.CorrelationIdWebFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.net.URI;

/**
 * 503 + Retry-After instead of a generic 500 when the gateway cannot reach what it depends on:
 * <ul>
 *   <li>the service behind a route refuses the connection or does not answer it in time
 *       ({@link ConnectException}; Netty's connect errors and connect timeouts extend it), e.g. no
 *       ready pod behind the Kubernetes Service;</li>
 *   <li>the public keys for checking tokens cannot be fetched from auth-service
 *       ({@link AuthenticationServiceException}).</li>
 * </ul>
 * Same ProblemDetail format and status policy as the services (ADR 14). Runs before Spring Boot's
 * default handler (order -1); every other error is passed on to it unchanged. PROGRESS issues 21 and 24.
 */
@Component
@Order(-2)
public class UnavailableBackendExceptionHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(UnavailableBackendExceptionHandler.class);

    private final ObjectMapper objectMapper;

    public UnavailableBackendExceptionHandler(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (!isUnavailable(ex) || response.isCommitted()) {
            return Mono.error(ex);      // not ours: Spring Boot's DefaultErrorWebExceptionHandler takes it
        }
        log.warn("{} {} -> 503, dependency unavailable: {}", exchange.getRequest().getMethod(),
                exchange.getRequest().getPath(), rootMessage(ex));

        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "The service behind this request is not reachable right now, please try again shortly");
        problem.setType(URI.create("https://hospital.local/problems/service-unavailable"));
        problem.setTitle("Service unavailable");
        problem.setInstance(URI.create(exchange.getRequest().getPath().value()));
        // CorrelationIdWebFilter has already put the (accepted or generated) ID on the response.
        String correlationId = response.getHeaders().getFirst(CorrelationIdWebFilter.HEADER);
        problem.setProperty("correlationId", correlationId != null ? correlationId
                : exchange.getRequest().getHeaders().getFirst(CorrelationIdWebFilter.HEADER));

        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, "10");
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        try {
            DataBuffer body = response.bufferFactory().wrap(objectMapper.writeValueAsBytes(problem));
            return response.writeWith(Mono.just(body));
        } catch (JsonProcessingException e) {
            return Mono.error(e);
        }
    }

    /** True when the error, or anything that caused it, means "a dependency is unreachable". */
    static boolean isUnavailable(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof ConnectException || t instanceof AuthenticationServiceException) {
                return true;
            }
        }
        return false;
    }

    private static String rootMessage(Throwable ex) {
        Throwable root = ex;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        return root.getClass().getSimpleName() + ": " + root.getMessage();
    }
}
