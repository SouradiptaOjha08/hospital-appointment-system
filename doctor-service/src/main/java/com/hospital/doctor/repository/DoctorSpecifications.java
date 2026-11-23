package com.hospital.doctor.repository;

import com.hospital.doctor.entity.Doctor;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

/** Optional doctor search filters; a null filter is ignored by Specification.allOf(). */
public final class DoctorSpecifications {

    private DoctorSpecifications() {
    }

    public static Specification<Doctor> inDepartment(Long departmentId) {
        return departmentId == null ? null
                : (root, query, cb) -> cb.equal(root.get("department").get("id"), departmentId);
    }

    public static Specification<Doctor> isActive(Boolean active) {
        return active == null ? null : (root, query, cb) -> cb.equal(root.get("active"), active);
    }

    public static Specification<Doctor> nameContains(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String pattern = like(name);
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("firstName")), pattern),
                cb.like(cb.lower(root.get("lastName")), pattern));
    }

    public static Specification<Doctor> specializationContains(String specialization) {
        if (specialization == null || specialization.isBlank()) {
            return null;
        }
        return (root, query, cb) -> cb.like(cb.lower(root.get("specialization")), like(specialization));
    }

    private static String like(String value) {
        return "%" + value.trim().toLowerCase(Locale.ROOT) + "%";
    }
}
