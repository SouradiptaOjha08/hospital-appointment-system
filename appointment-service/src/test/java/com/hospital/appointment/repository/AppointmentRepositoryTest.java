package com.hospital.appointment.repository;

import com.hospital.appointment.config.JpaAuditingConfig;
import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import com.hospital.appointment.security.SecurityAuditorAware;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The SQL-level guarantees, tested directly against the Flyway schema. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("test")
@Import({JpaAuditingConfig.class, SecurityAuditorAware.class})
class AppointmentRepositoryTest {

    private static final LocalDateTime TEN = LocalDateTime.of(2026, 12, 2, 10, 0);

    @Autowired
    private AppointmentRepository repository;

    /** The in-memory DB is shared with @SpringBootTest classes that commit rows: start empty. */
    @BeforeEach
    void empty() {
        repository.deleteAllInBatch();
    }

    @Test
    void uniqueIndexBlocksASecondLiveBookingOfTheSameSlot() {
        repository.saveAndFlush(appointment(20L, TEN));

        assertThatThrownBy(() -> repository.saveAndFlush(appointment(60L, TEN)))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_appointments_doctor_slot");
    }

    @Test
    void anyNumberOfCancelledRowsMayShareTheSlot() {
        for (long patient = 1; patient <= 3; patient++) {
            Appointment cancelled = appointment(patient * 10, TEN);
            cancelled.cancel("x");
            repository.saveAndFlush(cancelled);                          // active_slot = NULL: no clash
        }
        repository.saveAndFlush(appointment(40L, TEN));                  // one live booking still fits

        assertThat(repository.count()).isEqualTo(4);
        assertThat(repository.findTakenSlotStarts(1L, TEN.minusHours(1), TEN.plusHours(1))).containsExactly(TEN);
    }

    @Test
    void overlapQueryTreatsTouchingIntervalsAsFree() {
        repository.saveAndFlush(appointment(20L, TEN));                  // 10:00 - 10:30

        assertThat(overlaps(TEN.plusMinutes(30), TEN.plusMinutes(60))).isFalse();   // starts when it ends
        assertThat(overlaps(TEN.minusMinutes(30), TEN)).isFalse();                  // ends when it starts
        assertThat(overlaps(TEN.plusMinutes(15), TEN.plusMinutes(45))).isTrue();
        assertThat(overlaps(TEN.minusMinutes(30), TEN.plusMinutes(60))).isTrue();   // surrounds it
    }

    private boolean overlaps(LocalDateTime start, LocalDateTime end) {
        return repository.existsOverlapping(20L, AppointmentStatus.openStatuses(), start, end);
    }

    private static Appointment appointment(Long patientId, LocalDateTime start) {
        return Appointment.book(patientId, patientId / 10, 1L, 4L, start, start.plusMinutes(30), null);
    }
}
