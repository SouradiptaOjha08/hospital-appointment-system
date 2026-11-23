package com.hospital.appointment.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;

import static org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode.VIA_DTO;

/**
 * Serialises Page<T> as a stable JSON shape: {"content":[...],"page":{"size","number","totalElements","totalPages"}}
 * instead of Spring's internal PageImpl structure (which may change between versions).
 */
@Configuration
@EnableSpringDataWebSupport(pageSerializationMode = VIA_DTO)
public class WebConfig {
}
