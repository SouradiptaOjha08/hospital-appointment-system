package com.hospital.doctor.security;

import com.hospital.doctor.repository.DoctorRepository;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

/**
 * Used from SpEL in {@code @PreAuthorize("... @doctorSecurity.isSelf(#id, authentication)")}:
 * is the caller the doctor with this id? (doctor.user_id == JWT subject)
 */
@Component("doctorSecurity")
public class DoctorSecurity {

    private final DoctorRepository doctorRepository;

    public DoctorSecurity(DoctorRepository doctorRepository) {
        this.doctorRepository = doctorRepository;
    }

    public boolean isSelf(Long doctorId, Authentication authentication) {
        if (authentication == null || doctorId == null) {
            return false;
        }
        return doctorRepository.findById(doctorId)
                .map(d -> d.getUserId() != null && d.getUserId().toString().equals(authentication.getName()))
                .orElse(false);
    }
}
