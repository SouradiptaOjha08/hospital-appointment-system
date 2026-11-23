package com.hospital.doctor.repository;

import com.hospital.doctor.entity.Doctor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

/**
 * {@code @EntityGraph("department")} loads the department in the same SQL (a join) so that
 * mapping a page of 20 doctors does not fire 20 extra SELECTs (the N+1 problem).
 */
public interface DoctorRepository extends JpaRepository<Doctor, Long>, JpaSpecificationExecutor<Doctor> {

    @Override
    @EntityGraph(attributePaths = "department")
    Page<Doctor> findAll(Specification<Doctor> spec, Pageable pageable);

    @EntityGraph(attributePaths = "department")
    Optional<Doctor> findWithDepartmentById(Long id);

    @EntityGraph(attributePaths = "department")
    Optional<Doctor> findByUserId(Long userId);

    @EntityGraph(attributePaths = "department")
    List<Doctor> findByDepartmentIdAndActiveTrueOrderByLastNameAsc(Long departmentId);

    boolean existsByDepartmentId(Long departmentId);

    boolean existsByUserId(Long userId);

    boolean existsByUserIdAndIdNot(Long userId, Long id);
}
