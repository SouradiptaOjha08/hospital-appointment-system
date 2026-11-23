package com.hospital.gateway.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.util.List;

/**
 * Browser origins allowed to call the API ({@code hospital.cors.allowed-origins}).
 * Swagger UI served by the gateway itself is same-origin and needs no entry.
 */
@ConfigurationProperties("hospital.cors")
public record CorsProperties(@DefaultValue("http://localhost:3000") List<String> allowedOrigins) {
}
