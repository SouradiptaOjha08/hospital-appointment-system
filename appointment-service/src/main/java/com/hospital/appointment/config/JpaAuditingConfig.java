package com.hospital.appointment.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/**
 * Turns on created/updated auditing. Kept out of the main application class so that
 * {@code @WebMvcTest} slices (which have no JPA) still start.
 */
@Configuration
@EnableJpaAuditing(auditorAwareRef = "auditorAware")
public class JpaAuditingConfig {
}
