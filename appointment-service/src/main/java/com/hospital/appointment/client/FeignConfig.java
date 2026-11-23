package com.hospital.appointment.client;

import com.hospital.appointment.web.CorrelationIdFilter;
import feign.RequestInterceptor;
import feign.codec.ErrorDecoder;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Applied to both Feign clients (referenced from @FeignClient, deliberately NOT a @Configuration
 * so it is not picked up globally).
 */
public class FeignConfig {

    /**
     * Token relay: the downstream call carries the CALLER's JWT, so patient-service applies its
     * normal rules (a patient can only read their own profile) instead of trusting us blindly.
     * The correlation ID is forwarded too, so one booking can be followed through every log.
     */
    @Bean
    RequestInterceptor tokenAndCorrelationRelay() {
        return template -> {
            Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
            if (authentication instanceof JwtAuthenticationToken jwt) {
                template.header(HttpHeaders.AUTHORIZATION, "Bearer " + jwt.getToken().getTokenValue());
            }
            String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
            if (correlationId != null) {
                template.header(CorrelationIdFilter.HEADER, correlationId);
            }
        };
    }

    @Bean
    ErrorDecoder downstreamErrorDecoder() {
        return new DownstreamErrorDecoder();
    }
}
