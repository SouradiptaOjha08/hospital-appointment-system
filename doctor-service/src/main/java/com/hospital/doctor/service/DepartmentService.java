package com.hospital.doctor.service;

import com.hospital.doctor.cache.CacheNames;
import com.hospital.doctor.dto.DepartmentRequest;
import com.hospital.doctor.dto.DepartmentResponse;
import com.hospital.doctor.entity.Department;
import com.hospital.doctor.exception.ConflictException;
import com.hospital.doctor.exception.ResourceNotFoundException;
import com.hospital.doctor.repository.DepartmentRepository;
import com.hospital.doctor.repository.DoctorRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.Caching;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class DepartmentService {

    private final DepartmentRepository departmentRepository;
    private final DoctorRepository doctorRepository;

    public DepartmentService(DepartmentRepository departmentRepository, DoctorRepository doctorRepository) {
        this.departmentRepository = departmentRepository;
        this.doctorRepository = doctorRepository;
    }

    @Cacheable(cacheNames = CacheNames.DEPARTMENTS, key = "'all'")
    @Transactional(readOnly = true)
    public List<DepartmentResponse> findAll() {
        return departmentRepository.findAllByOrderByNameAsc().stream().map(DepartmentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public DepartmentResponse get(Long id) {
        return DepartmentResponse.from(find(id));
    }

    @CacheEvict(cacheNames = CacheNames.DEPARTMENTS, allEntries = true)
    @Transactional
    public DepartmentResponse create(DepartmentRequest request) {
        String name = request.name().trim();
        if (departmentRepository.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Department '" + name + "' already exists");
        }
        return DepartmentResponse.from(departmentRepository.save(new Department(name, request.description())));
    }

    /** The department name is copied into cached doctor views, so those are evicted too. */
    @Caching(evict = {
            @CacheEvict(cacheNames = CacheNames.DEPARTMENTS, allEntries = true),
            @CacheEvict(cacheNames = CacheNames.DEPARTMENT_DOCTORS, allEntries = true),
            @CacheEvict(cacheNames = CacheNames.DOCTOR, allEntries = true)})
    @Transactional
    public DepartmentResponse update(Long id, DepartmentRequest request) {
        Department department = find(id);
        String name = request.name().trim();
        if (departmentRepository.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Department '" + name + "' already exists");
        }
        department.update(name, request.description());
        return DepartmentResponse.from(departmentRepository.saveAndFlush(department));
    }

    @Caching(evict = {
            @CacheEvict(cacheNames = CacheNames.DEPARTMENTS, allEntries = true),
            @CacheEvict(cacheNames = CacheNames.DEPARTMENT_DOCTORS, key = "#id")})
    @Transactional
    public void delete(Long id) {
        Department department = find(id);
        if (doctorRepository.existsByDepartmentId(id)) {
            throw new ConflictException("Department still has doctors; move or deactivate them first");
        }
        departmentRepository.delete(department);
    }

    Department find(Long id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department " + id + " not found"));
    }
}
