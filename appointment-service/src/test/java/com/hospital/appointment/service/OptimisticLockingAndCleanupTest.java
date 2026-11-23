package com.hospital.appointment.service;

import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.entity.IdempotencyRecord;
import com.hospital.appointment.repository.AppointmentRepository;
import com.hospital.appointment.repository.IdempotencyRecordRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class OptimisticLockingAndCleanupTest {

    @Autowired
    private AppointmentRepository appointments;
    @Autowired
    private IdempotencyRecordRepository idempotencyRecords;
    @Autowired
    private IdempotencyCleanupJob cleanupJob;
    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clean() {
        appointments.deleteAllInBatch();
        idempotencyRecords.deleteAllInBatch();
    }

    /**
     * The doctor confirms and the patient cancels at the same moment. Both read version 0; the first
     * write makes it version 1; the second write still says "version 0" and is rejected instead of
     * silently overwriting the confirmation (a lost update).
     */
    @Test
    void secondOfTwoConcurrentUpdatesIsRejected() {
        LocalDateTime start = LocalDateTime.of(2026, 12, 2, 10, 0);
        Long id = appointments.save(Appointment.book(20L, 2L, 1L, 4L, start, start.plusMinutes(30), null)).getId();
        Appointment doctorsCopy = appointments.findById(id).orElseThrow();
        Appointment patientsCopy = appointments.findById(id).orElseThrow();

        doctorsCopy.transitionTo(AppointmentStatus.CONFIRMED);
        appointments.saveAndFlush(doctorsCopy);
        patientsCopy.cancel("changed my mind");

        assertThatThrownBy(() -> appointments.saveAndFlush(patientsCopy))
                .isInstanceOf(ObjectOptimisticLockingFailureException.class);
        Appointment stored = appointments.findById(id).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(AppointmentStatus.CONFIRMED);
        assertThat(stored.getVersion()).isEqualTo(1L);
    }

    @Test
    void expiredIdempotencyKeysArePurged() {
        idempotencyRecords.save(new IdempotencyRecord("old", 2L, "h".repeat(64)));
        idempotencyRecords.save(new IdempotencyRecord("fresh", 2L, "h".repeat(64)));
        jdbc.update("UPDATE idempotency_keys SET created_at = DATEADD('HOUR', -25, created_at) WHERE idempotency_key = 'old'");

        assertThat(cleanupJob.purgeExpired()).isEqualTo(1);
        assertThat(idempotencyRecords.findAll()).extracting(IdempotencyRecord::getKey).containsExactly("fresh");
    }
}
