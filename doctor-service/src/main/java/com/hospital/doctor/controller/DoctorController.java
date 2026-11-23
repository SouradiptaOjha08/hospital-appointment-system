package com.hospital.doctor.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import com.hospital.doctor.dto.DoctorRequest;
import com.hospital.doctor.dto.DoctorResponse;
import com.hospital.doctor.security.CurrentUser;
import com.hospital.doctor.service.DoctorService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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
@RequestMapping("/api/doctors")
@Tag(name = "Doctors", description = "Search, my profile (DOCTOR), manage (ADMIN)")
public class DoctorController {

    private final DoctorService doctorService;

    public DoctorController(DoctorService doctorService) {
        this.doctorService = doctorService;
    }

    /** e.g. /api/doctors?departmentId=1&name=meh&active=true&page=0&size=10&sort=lastName */
    @GetMapping
    public Page<DoctorResponse> search(@RequestParam(required = false) Long departmentId,
                                       @RequestParam(required = false) String name,
                                       @RequestParam(required = false) String specialization,
                                       @RequestParam(required = false) Boolean active,
                                       @PageableDefault(size = 20, sort = "lastName") Pageable pageable) {
        return doctorService.search(departmentId, name, specialization, active, pageable);
    }

    /** The doctor profile linked to the caller's DOCTOR login. */
    @GetMapping("/me")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorResponse me() {
        return doctorService.getByUserId(CurrentUser.get().userId());
    }

    @GetMapping("/{id}")
    public DoctorResponse get(@PathVariable Long id) {
        return doctorService.get(id);
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<DoctorResponse> create(@Valid @RequestBody DoctorRequest request) {
        DoctorResponse created = doctorService.create(request);
        return ResponseEntity.created(URI.create("/api/doctors/" + created.id())).body(created);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public DoctorResponse update(@PathVariable Long id, @Valid @RequestBody DoctorRequest request) {
        return doctorService.update(id, request);
    }
}
