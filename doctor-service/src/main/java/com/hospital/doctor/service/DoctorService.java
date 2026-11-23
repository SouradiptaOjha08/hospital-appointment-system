package com.hospital.doctor.service;

import com.hospital.doctor.cache.CacheNames;
import com.hospital.doctor.dto.DoctorRequest;
import com.hospital.doctor.dto.DoctorResponse;
import com.hospital.doctor.entity.Department;
import com.hospital.doctor.entity.Doctor;
import com.hospital.doctor.exception.BadRequestException;
import com.hospital.doctor.exception.ConflictException;
import com.hospital.doctor.exception.ResourceNotFoundException;
import com.hospital.doctor.repository.DoctorRepository;
import com.hospital.doctor.repository.DoctorSpecifications;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class DoctorService {

    /** Slot lengths that divide an hour evenly, so slots line up on the clock (09:00, 09:15, ...). */
    static final Set<Integer> ALLOWED_SLOT_LENGTHS = Set.of(10, 15, 20, 30, 45, 60);

    private final DoctorRepository doctorRepository;
    private final DepartmentService departmentService;

    public DoctorService(DoctorRepository doctorRepository, DepartmentService departmentService) {
        this.doctorRepository = doctorRepository;
        this.departmentService = departmentService;
    }

    /**
     * Paged search. Not cached on purpose: every filter/page/sort combination would be its own
     * cache entry with a poor hit rate, and correct eviction would be hard.
     */
    @Transactional(readOnly = true)
    public Page<DoctorResponse> search(Long departmentId, String name, String specialization, Boolean active,
                                       Pageable pageable) {
        // allOf = AND of every filter; null filters (parameter not given) are skipped
        Specification<Doctor> spec = Specification.allOf(
                DoctorSpecifications.inDepartment(departmentId),
                DoctorSpecifications.nameContains(name),
                DoctorSpecifications.specializationContains(specialization),
                DoctorSpecifications.isActive(active));
        return doctorRepository.findAll(spec, pageable).map(DoctorResponse::from);
    }

    @Cacheable(cacheNames = CacheNames.DOCTOR, key = "#id")
    @Transactional(readOnly = true)
    public DoctorResponse get(Long id) {
        return DoctorResponse.from(doctorRepository.findWithDepartmentById(id)
                .orElseThrow(() -> notFound(id)));
    }

    @Transactional(readOnly = true)
    public DoctorResponse getByUserId(long userId) {
        return DoctorResponse.from(doctorRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("No doctor profile is linked to this account")));
    }

    /** Small, frequently read list (patients browse it): cached per department. */
    @Cacheable(cacheNames = CacheNames.DEPARTMENT_DOCTORS, key = "#departmentId")
    @Transactional(readOnly = true)
    public List<DoctorResponse> listActiveInDepartment(Long departmentId) {
        departmentService.find(departmentId);
        return doctorRepository.findByDepartmentIdAndActiveTrueOrderByLastNameAsc(departmentId).stream()
                .map(DoctorResponse::from).toList();
    }

    @CacheEvict(cacheNames = CacheNames.DEPARTMENT_DOCTORS, allEntries = true)
    @Transactional
    public DoctorResponse create(DoctorRequest request) {
        if (request.userId() != null && doctorRepository.existsByUserId(request.userId())) {
            throw new ConflictException("User " + request.userId() + " is already linked to a doctor");
        }
        Doctor doctor = new Doctor(request.userId());
        apply(doctor, request, true);
        return DoctorResponse.from(doctorRepository.save(doctor));
    }

    /** Slot length or active flag may change, so cached slots are evicted as well. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheNames.DOCTOR, key = "#id"),
            @CacheEvict(cacheNames = CacheNames.DEPARTMENT_DOCTORS, allEntries = true),
            @CacheEvict(cacheNames = CacheNames.SLOTS, allEntries = true)})
    @Transactional
    public DoctorResponse update(Long id, DoctorRequest request) {
        Doctor doctor = doctorRepository.findWithDepartmentById(id).orElseThrow(() -> notFound(id));
        if (request.userId() != null && doctorRepository.existsByUserIdAndIdNot(request.userId(), id)) {
            throw new ConflictException("User " + request.userId() + " is already linked to a doctor");
        }
        if (request.userId() != null) {
            doctor.linkUser(request.userId());
        }
        apply(doctor, request, doctor.isActive());
        return DoctorResponse.from(doctorRepository.saveAndFlush(doctor));
    }

    Doctor findEntity(Long id) {
        return doctorRepository.findById(id).orElseThrow(() -> notFound(id));
    }

    private void apply(Doctor doctor, DoctorRequest r, boolean activeIfMissing) {
        if (!ALLOWED_SLOT_LENGTHS.contains(r.slotLengthMinutes())) {
            throw new BadRequestException("slotLengthMinutes must be one of 10, 15, 20, 30, 45, 60");
        }
        Department department = departmentService.find(r.departmentId());
        doctor.updateDetails(department, r.firstName().trim(), r.lastName().trim(), r.specialization().trim(),
                r.email().trim().toLowerCase(Locale.ROOT), r.phone(), r.slotLengthMinutes(),
                r.active() == null ? activeIfMissing : r.active());
    }

    private static ResourceNotFoundException notFound(Long id) {
        return new ResourceNotFoundException("Doctor " + id + " not found");
    }
}
