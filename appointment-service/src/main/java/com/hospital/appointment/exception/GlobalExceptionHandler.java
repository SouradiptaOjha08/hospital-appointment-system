package com.hospital.appointment.exception;

import com.hospital.appointment.client.DownstreamClientException;
import com.hospital.appointment.client.DownstreamUnavailableException;
import com.hospital.appointment.web.CorrelationIdFilter;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.ConcurrencyFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.mapping.PropertyReferenceException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.lang.Nullable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.firewall.RequestRejectedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One place that turns exceptions into RFC 7807 ProblemDetail responses.
 * Extending {@link ResponseEntityExceptionHandler} covers all standard Spring MVC errors
 * (bad JSON, wrong type in a query parameter, unknown URL ...); the methods below add ours.
 */
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);
    private static final String TYPE_BASE = "https://hospital.local/problems/";

    @ExceptionHandler(ResourceNotFoundException.class)
    ProblemDetail handleNotFound(ResourceNotFoundException ex, HttpServletRequest request) {
        return problem(HttpStatus.NOT_FOUND, "not-found", "Resource not found", ex.getMessage(), request);
    }

    @ExceptionHandler(ConflictException.class)
    ProblemDetail handleConflict(ConflictException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, "conflict", "Conflict", ex.getMessage(), request);
        problem.setProperty("code", ex.code());
        return problem;
    }

    @ExceptionHandler(BadRequestException.class)
    ProblemDetail handleBadRequest(BadRequestException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "bad-request", "Bad request", ex.getMessage(), request);
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail handleBusinessRule(BusinessRuleException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(HttpStatus.UNPROCESSABLE_ENTITY, "business-rule", "Business rule violated",
                ex.getMessage(), request);
        problem.setProperty("code", ex.code());
        return problem;
    }

    /** A dependency is down or its circuit is open: 503 + Retry-After, nothing was changed. */
    @ExceptionHandler(DownstreamUnavailableException.class)
    ResponseEntity<ProblemDetail> handleUnavailable(DownstreamUnavailableException ex, HttpServletRequest request) {
        log.warn("Dependency unavailable on {} {}: {} ({})", request.getMethod(), request.getRequestURI(),
                ex.getMessage(), ex.getCause() == null ? "-" : ex.getCause().toString());
        ProblemDetail problem = problem(HttpStatus.SERVICE_UNAVAILABLE, "service-unavailable", "Service unavailable",
                ex.getMessage(), request);
        problem.setProperty("service", ex.service());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).header(HttpHeaders.RETRY_AFTER, "10").body(problem);
    }

    /** Another service refused our call: 401/403 means the caller is not allowed; anything else is our bug. */
    @ExceptionHandler(DownstreamClientException.class)
    ProblemDetail handleDownstreamClient(DownstreamClientException ex, HttpServletRequest request) {
        if (ex.status() == 401 || ex.status() == 403) {
            return problem(HttpStatus.FORBIDDEN, "forbidden", "Forbidden",
                    "You do not have permission to perform this action", request);
        }
        log.error("Downstream rejected our request: {}", ex.getMessage());
        return problem(HttpStatus.BAD_GATEWAY, "bad-gateway", "Bad gateway",
                "A dependent service rejected the request", request);
    }

    /** Lock wait timeout / deadlock from the database: another request is writing the same rows. */
    @ExceptionHandler(ConcurrencyFailureException.class)
    ProblemDetail handleConcurrency(ConcurrencyFailureException ex, HttpServletRequest request) {
        ProblemDetail problem = problem(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The resource was modified by another request; reload and try again", request);
        problem.setProperty("code", "CONCURRENT_MODIFICATION");
        return problem;
    }

    /** A unique index or foreign key refused the write (e.g. two requests raced). */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "conflict", "Conflict",
                "The request conflicts with existing data", request);
    }

    /** @Version check failed: someone else changed the row between our read and our write. */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    ProblemDetail handleOptimisticLock(OptimisticLockingFailureException ex, HttpServletRequest request) {
        return problem(HttpStatus.CONFLICT, "concurrent-modification", "Concurrent modification",
                "The resource was modified by another request; reload and try again", request);
    }

    /** ?sort=unknownField */
    @ExceptionHandler(PropertyReferenceException.class)
    ProblemDetail handleBadSort(PropertyReferenceException ex, HttpServletRequest request) {
        return problem(HttpStatus.BAD_REQUEST, "bad-request", "Bad request",
                "Unknown sort property '" + ex.getPropertyName() + "'", request);
    }

    /** Thrown by @PreAuthorize or by our own ownership checks. */
    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return problem(HttpStatus.FORBIDDEN, "forbidden", "Forbidden",
                "You do not have permission to perform this action", request);
    }

    /** Spring Security's StrictHttpFirewall refused the request (e.g. line break in a header). */
    @ExceptionHandler(RequestRejectedException.class)
    ProblemDetail handleRejected(RequestRejectedException ex, HttpServletRequest request) {
        log.warn("Rejected request {} {}: {}", request.getMethod(), request.getRequestURI(), ex.getMessage());
        return problem(HttpStatus.BAD_REQUEST, "request-rejected", "Request rejected",
                "The request contains characters that are not allowed", request);
    }

    /** Last resort: log the stack trace, but never leak internals to the client. */
    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, "internal-error", "Internal server error",
                "An unexpected error occurred", request);
    }

    /** Bean Validation failures on a request body: 400 with one entry per invalid field. */
    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex,
                                                                  HttpHeaders headers, HttpStatusCode status,
                                                                  WebRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST,
                "One or more fields are invalid");
        problem.setType(URI.create(TYPE_BASE + "validation"));
        problem.setTitle("Validation failed");
        List<Map<String, String>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(e -> Map.of("field", e.getField(),
                        "message", e.getDefaultMessage() == null ? "is invalid" : e.getDefaultMessage()))
                .toList();
        problem.setProperty("errors", errors);
        return handleExceptionInternal(ex, problem, headers, HttpStatus.BAD_REQUEST, request);
    }

    /** Every ProblemDetail produced by the base class gets the request path and correlation ID. */
    @Override
    protected ResponseEntity<Object> createResponseEntity(@Nullable Object body, HttpHeaders headers,
                                                          HttpStatusCode statusCode, WebRequest request) {
        if (body instanceof ProblemDetail problem) {
            // Spring's own errors (unreadable JSON, wrong method, wrong content type, ...) come with the
            // placeholder type "about:blank"; give them ours, e.g. .../problems/bad-request (PROGRESS issue 26).
            if (problem.getType() == null || "about:blank".equals(problem.getType().toString())) {
                problem.setType(URI.create(TYPE_BASE + slug(statusCode)));
            }
            if (problem.getInstance() == null && request instanceof ServletWebRequest servlet) {
                problem.setInstance(URI.create(servlet.getRequest().getRequestURI()));
            }
            problem.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
        }
        return super.createResponseEntity(body, headers, statusCode, request);
    }

    private static ProblemDetail problem(HttpStatus status, String slug, String title, String detail,
                                         HttpServletRequest request) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setType(URI.create(TYPE_BASE + slug));
        problem.setTitle(title);
        problem.setInstance(URI.create(request.getRequestURI()));
        problem.setProperty("correlationId", MDC.get(CorrelationIdFilter.MDC_KEY));
        return problem;
    }

    /** 405 -> "method-not-allowed": the reason phrase in lower case with hyphens, like our own slugs. */
    static String slug(HttpStatusCode statusCode) {
        HttpStatus status = HttpStatus.resolve(statusCode.value());
        String phrase = status != null ? status.getReasonPhrase() : "error";
        return phrase.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }
}
