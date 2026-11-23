package com.hospital.patient.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import com.hospital.patient.dto.PatientRequest;
import com.hospital.patient.dto.PatientResponse;
import com.hospital.patient.security.CurrentUser;
import com.hospital.patient.service.PatientService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/patients")
@Tag(name = "Patients", description = "Own profile (PATIENT) and search (ADMIN)")
public class PatientController {

    private final PatientService patientService;

    public PatientController(PatientService patientService) {
        this.patientService = patientService;
    }

    /** A patient creates their own profile once, after registering. */
    @PostMapping("/me")
    @PreAuthorize("hasRole('PATIENT')")
    public ResponseEntity<PatientResponse> createMyProfile(@Valid @RequestBody PatientRequest request) {
        PatientResponse created = patientService.createMyProfile(CurrentUser.get(), request);
        return ResponseEntity.created(URI.create("/api/patients/" + created.id())).body(created);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('PATIENT')")
    public PatientResponse getMyProfile() {
        return patientService.getMyProfile(CurrentUser.get());
    }

    @PutMapping("/me")
    @PreAuthorize("hasRole('PATIENT')")
    public PatientResponse updateMyProfile(@Valid @RequestBody PatientRequest request) {
        return patientService.updateMyProfile(CurrentUser.get(), request);
    }

    /** ADMIN: any patient. PATIENT: only their own id (checked in the service). */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'PATIENT')")
    public PatientResponse getById(@PathVariable Long id) {
        return patientService.getById(CurrentUser.get(), id);
    }

    /** ADMIN search, e.g. /api/patients?name=sha&page=0&size=20&sort=lastName,asc */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public Page<PatientResponse> search(@RequestParam(required = false) String name,
                                        @RequestParam(required = false) String email,
                                        @PageableDefault(size = 20, sort = "lastName", direction = Sort.Direction.ASC)
                                        Pageable pageable) {
        return patientService.search(name, email, pageable);
    }
}
