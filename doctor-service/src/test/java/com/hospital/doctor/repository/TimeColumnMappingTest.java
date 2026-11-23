package com.hospital.doctor.repository;

import com.hospital.doctor.config.JpaAuditingConfig;
import com.hospital.doctor.entity.Department;
import com.hospital.doctor.entity.Doctor;
import com.hospital.doctor.entity.WorkingHours;
import com.hospital.doctor.security.SecurityAuditorAware;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.Timestamp;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Regression test for a bug found when running against MySQL: with hibernate.jdbc.time_zone=UTC,
 * a TIME column written as '09:00' by SQL (the seed) was read by JPA as 14:30 on a JVM in IST.
 * Wall-clock values (TIME, DATE) must come back exactly as written, whatever the JVM time zone;
 * instants (audit columns) must be stored in UTC.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({JpaAuditingConfig.class, SecurityAuditorAware.class})
class TimeColumnMappingTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private WorkingHoursRepository workingHoursRepository;
    @Autowired
    private DepartmentRepository departmentRepository;
    @Autowired
    private DoctorRepository doctorRepository;

    @Test
    void timeWrittenBySqlIsReadUnchangedByJpa() {
        long doctorId = newDoctor();
        jdbc.update("INSERT INTO working_hours (doctor_id, day_of_week, start_time, end_time, version, created_at,"
                + " updated_at) VALUES (?, 'MONDAY', '09:00:00', '13:00:00', 0, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                doctorId);
        entityManager.clear();

        WorkingHours read = workingHoursRepository.findByDoctorId(doctorId).getFirst();

        assertThat(read.getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(read.getEndTime()).isEqualTo(LocalTime.of(13, 0));
    }

    @Test
    void timeWrittenByJpaIsStoredUnchangedForSql() {
        long doctorId = newDoctor();
        workingHoursRepository.saveAndFlush(
                new WorkingHours(doctorId, DayOfWeek.TUESDAY, LocalTime.of(9, 0), LocalTime.of(12, 30)));

        String stored = jdbc.queryForObject(
                "SELECT CAST(start_time AS VARCHAR(8)) FROM working_hours WHERE doctor_id = ?", String.class, doctorId);

        assertThat(stored).isEqualTo("09:00:00");
    }

    @Test
    void auditInstantIsStoredAsUtcWallClock() {
        Instant before = Instant.now();
        long doctorId = newDoctor();

        Timestamp stored = jdbc.queryForObject("SELECT created_at FROM doctors WHERE id = ?", Timestamp.class, doctorId);

        // created_at column holds the UTC wall-clock time, e.g. 18:05 when it is 23:35 in India
        Instant storedAsUtc = stored.toLocalDateTime().toInstant(java.time.ZoneOffset.UTC);
        assertThat(Duration.between(before, storedAsUtc).abs()).isLessThan(Duration.ofMinutes(1));
    }

    private long newDoctor() {
        Department department = departmentRepository.saveAndFlush(new Department("Dept " + System.nanoTime(), null));
        Doctor doctor = new Doctor(null);
        doctor.updateDetails(department, "Anil", "Mehta", "Cardiology", "a@h.example", "+911140000001", 30, true);
        return doctorRepository.saveAndFlush(doctor).getId();
    }
}
