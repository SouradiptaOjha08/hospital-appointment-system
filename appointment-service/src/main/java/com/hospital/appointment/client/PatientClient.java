package com.hospital.appointment.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

/**
 * Declarative HTTP client: Feign generates the implementation from these Spring MVC annotations.
 * The URL comes from config (localhost, a compose service name, or Kubernetes Service DNS),
 * so no service registry is needed. The caller's JWT is relayed by {@link FeignConfig}.
 */
@FeignClient(name = "patient-service", url = "${hospital.clients.patient-service-url}", configuration = FeignConfig.class)
public interface PatientClient {

    @GetMapping("/api/patients/me")
    PatientSummary me();

    @GetMapping("/api/patients/{id}")
    PatientSummary byId(@PathVariable("id") Long id);
}
