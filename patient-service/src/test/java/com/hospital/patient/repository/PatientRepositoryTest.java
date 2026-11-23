package com.hospital.patient.repository;

import com.hospital.patient.config.JpaAuditingConfig;
import com.hospital.patient.entity.Gender;
import com.hospital.patient.entity.Patient;
import com.hospital.patient.security.SecurityAuditorAware;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({JpaAuditingConfig.class, SecurityAuditorAware.class})
class PatientRepositoryTest {

    @Autowired
    private PatientRepository repository;

    @BeforeEach
    void seed() {
        repository.save(patient(2L, "Priya", "Sharma", "priya@example.com"));
        repository.save(patient(3L, "Rahul", "Verma", "rahul@example.com"));
        repository.saveAndFlush(patient(4L, "Neha", "Sharma", "neha@example.com"));
    }

    @Test
    void blankFiltersMatchEveryone() {
        Specification<Patient> spec = Specification.allOf(PatientSpecifications.nameContains(" "),
                PatientSpecifications.emailEquals(null));
        assertThat(repository.findAll(spec, PageRequest.of(0, 10)).getTotalElements()).isEqualTo(3);
    }

    @Test
    void nameMatchesFirstOrLastNameIgnoringCase() {
        assertThat(repository.findAll(PatientSpecifications.nameContains("sHaRmA"))).hasSize(2);
        assertThat(repository.findAll(PatientSpecifications.nameContains("rahu"))).hasSize(1);
    }

    @Test
    void filtersCombineWithAnd() {
        Specification<Patient> spec = Specification.allOf(PatientSpecifications.nameContains("sharma"),
                PatientSpecifications.emailEquals("NEHA@example.com"));
        assertThat(repository.findAll(spec)).extracting(Patient::getFirstName).containsExactly("Neha");
    }

    @Test
    void oneProfilePerUserIsEnforcedByTheDatabase() {
        assertThatThrownBy(() -> repository.saveAndFlush(patient(2L, "Dup", "Licate", "d@example.com")))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private static Patient patient(Long userId, String first, String last, String email) {
        Patient p = new Patient(userId);
        p.updateDetails(first, last, LocalDate.of(1990, 1, 1), Gender.FEMALE, "+919876543210", email,
                null, null, null);
        return p;
    }
}
