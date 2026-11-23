package com.hospital.auth.dto;

import com.hospital.auth.entity.Role;
import com.hospital.auth.entity.User;

import java.time.Instant;

/** Public view of a user: never exposes the password hash. */
public record UserResponse(Long id, String username, String email, Role role, boolean enabled, Instant createdAt) {

    public static UserResponse from(User user) {
        return new UserResponse(user.getId(), user.getUsername(), user.getEmail(), user.getRole(),
                user.isEnabled(), user.getCreatedAt());
    }
}
