package com.hospital.appointment.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Clock;
import java.time.ZoneId;

/**
 * The hospital's wall clock. Dates and times in this service (birthdays, working hours, slots)
 * are hospital-local, so "today" must be computed in the hospital time zone, not the server's
 * (containers usually run in UTC). Tests replace this bean with a fixed clock.
 */
@Configuration
public class ClockConfig {

    @Bean
    Clock clock(@Value("${hospital.time-zone:Asia/Kolkata}") String zone) {
        return Clock.system(ZoneId.of(zone));
    }
}
