package com.hospital.appointment.support;

import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;

import java.util.List;

/**
 * Builds an already-validated JWT for MockMvc: same shape as auth-service issues
 * (sub = user id, roles claim), so CurrentUser and @PreAuthorize behave as in production.
 */
public final class TestJwt {

    private TestJwt() {
    }

    public static JwtRequestPostProcessor user(long userId, String role) {
        return SecurityMockMvcRequestPostProcessors.jwt()
                .jwt(j -> j.subject(String.valueOf(userId)).claim("roles", List.of(role)))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }
}
