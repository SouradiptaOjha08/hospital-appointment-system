package com.hospital.auth.dto;

/** OAuth2-style token response. expiresIn is in seconds. */
public record TokenResponse(String accessToken, String tokenType, long expiresIn, String role) {
}
