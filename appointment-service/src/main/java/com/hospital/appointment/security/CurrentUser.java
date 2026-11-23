package com.hospital.appointment.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * The caller, as described by the validated JWT: user id (the "sub" claim) and roles.
 * The service layer uses it for ownership rules ("a patient may only see their own profile").
 */
public record CurrentUser(long userId, Set<String> roles) {

    public static CurrentUser get() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken token)) {
            throw new AccessDeniedException("No authenticated user");
        }
        Set<String> roles = token.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .collect(Collectors.toUnmodifiableSet());
        return new CurrentUser(Long.parseLong(token.getName()), roles);
    }

    public boolean isAdmin() {
        return roles.contains("ADMIN");
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }
}
