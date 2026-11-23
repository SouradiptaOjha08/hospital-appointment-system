package com.hospital.appointment.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Turns on @Scheduled jobs (idempotency-key cleanup). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
