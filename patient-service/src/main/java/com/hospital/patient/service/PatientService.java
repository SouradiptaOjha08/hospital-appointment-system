package com.hospital.patient.service;

import com.hospital.patient.dto.PatientRequest;
import com.hospital.patient.dto.PatientResponse;
import com.hospital.patient.entity.Patient;
import com.hospital.patient.exception.ConflictException;
import com.hospital.patient.exception.ResourceNotFoundException;
import com.hospital.patient.repository.PatientRepository;
import com.hospital.patient.repository.PatientSpecifications;
import com.hospital.patient.security.CurrentUser;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;

/**
 * Patient profiles. Ownership rule: a PATIENT works only with the profile linked to their own
 * user id (taken from the token, never from the request), an ADMIN can read any profile.
 */
@Service
public class PatientService {

    private final PatientRepository patientRepository;

    public PatientService(PatientRepository patientRepository) {
        this.patientRepository = patientRepository;
    }

    @Transactional
    public PatientResponse createMyProfile(CurrentUser user, PatientRequest request) {
        if (patientRepository.existsByUserId(user.userId())) {
            throw new ConflictException("A profile already exists for this account");
        }
        Patient patient = new Patient(user.userId());
        apply(patient, request);
        return PatientResponse.from(patientRepository.save(patient));
    }

    @Transactional(readOnly = true)
    public PatientResponse getMyProfile(CurrentUser user) {
        return PatientResponse.from(findByUser(user));
    }

    @Transactional
    public PatientResponse updateMyProfile(CurrentUser user, PatientRequest request) {
        Patient patient = findByUser(user);
        apply(patient, request);
        // saveAndFlush: the UPDATE (and @Version check) runs now, so updatedAt in the response is fresh
        return PatientResponse.from(patientRepository.saveAndFlush(patient));
    }

    @Transactional(readOnly = true)
    public PatientResponse getById(CurrentUser user, Long id) {
        Patient patient = patientRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Patient " + id + " not found"));
        if (!user.isAdmin() && !patient.getUserId().equals(user.userId())) {
            throw new AccessDeniedException("Not your profile");
        }
        return PatientResponse.from(patient);
    }

    @Transactional(readOnly = true)
    public Page<PatientResponse> search(String name, String email, Pageable pageable) {
        // allOf = AND of every filter; null filters (parameter not given) are skipped
        Specification<Patient> spec = Specification.allOf(
                PatientSpecifications.nameContains(name),
                PatientSpecifications.emailEquals(email));
        return patientRepository.findAll(spec, pageable).map(PatientResponse::from);
    }

    private Patient findByUser(CurrentUser user) {
        return patientRepository.findByUserId(user.userId())
                .orElseThrow(() -> new ResourceNotFoundException("No patient profile for this account yet"));
    }

    private static void apply(Patient patient, PatientRequest r) {
        patient.updateDetails(r.firstName().trim(), r.lastName().trim(), r.dateOfBirth(), r.gender(),
                r.phone(), r.email().trim().toLowerCase(Locale.ROOT), r.bloodGroup(),
                r.emergencyContactName(), r.emergencyContactPhone());
    }
}
