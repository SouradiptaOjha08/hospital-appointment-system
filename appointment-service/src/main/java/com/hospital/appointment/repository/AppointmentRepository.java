package com.hospital.appointment.repository;

import com.hospital.appointment.entity.Appointment;
import com.hospital.appointment.entity.AppointmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

public interface AppointmentRepository extends JpaRepository<Appointment, Long>, JpaSpecificationExecutor<Appointment> {

    /**
     * Rule 2: does the patient already have an open appointment overlapping [start, end)?
     * Two intervals overlap when each starts before the other ends.
     */
    @Query("""
            select count(a) > 0 from Appointment a
            where a.patientId = :patientId and a.status in :statuses
              and a.slotStart < :end and a.slotEnd > :start
            """)
    boolean existsOverlapping(Long patientId, Collection<AppointmentStatus> statuses,
                              LocalDateTime start, LocalDateTime end);

    /** Slot starts of a doctor that are taken (not cancelled) in [from, to): used for availability. */
    @Query("""
            select a.slotStart from Appointment a
            where a.doctorId = :doctorId and a.activeSlot = true
              and a.slotStart >= :from and a.slotStart < :to
            """)
    List<LocalDateTime> findTakenSlotStarts(Long doctorId, LocalDateTime from, LocalDateTime to);
}
