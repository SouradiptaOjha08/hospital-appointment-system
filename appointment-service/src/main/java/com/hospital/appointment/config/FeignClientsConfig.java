package com.hospital.appointment.config;

import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.context.annotation.Configuration;

/** Scans for @FeignClient interfaces. Kept off the main class so @WebMvcTest slices stay light. */
@Configuration
@EnableFeignClients(basePackages = "com.hospital.appointment.client")
public class FeignClientsConfig {
}
