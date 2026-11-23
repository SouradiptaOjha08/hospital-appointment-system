package com.hospital.appointment.security;

import org.springframework.data.domain.AuditorAware;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Supplies created_by / updated_by: the JWT subject (user id) when a token is present,
 * otherwise "anonymous" (e.g. self-registration). Seed data uses "system".
 */
@Component("auditorAware")
public class SecurityAuditorAware implements AuditorAware<String> {

    static final String ANONYMOUS = "anonymous";

    @Override
    public Optional<String> getCurrentAuditor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof JwtAuthenticationToken jwt) {
            return Optional.of(jwt.getName());
        }
        return Optional.of(ANONYMOUS);
    }
}
