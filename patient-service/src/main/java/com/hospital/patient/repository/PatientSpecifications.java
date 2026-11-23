package com.hospital.patient.repository;

import com.hospital.patient.entity.Patient;
import org.springframework.data.jpa.domain.Specification;

import java.util.Locale;

/**
 * Optional search filters, combined with AND. A null/blank filter returns null, which
 * Specification.allOf simply ignores, so one query method serves every combination.
 */
public final class PatientSpecifications {

    private PatientSpecifications() {
    }

    /** Case-insensitive "contains" on first or last name. */
    public static Specification<Patient> nameContains(String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        String pattern = "%" + name.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, query, cb) -> cb.or(
                cb.like(cb.lower(root.get("firstName")), pattern),
                cb.like(cb.lower(root.get("lastName")), pattern));
    }

    public static Specification<Patient> emailEquals(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        return (root, query, cb) -> cb.equal(cb.lower(root.get("email")), email.trim().toLowerCase(Locale.ROOT));
    }
}
