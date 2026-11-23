package com.hospital.doctor.repository;

import com.hospital.doctor.entity.WorkingHours;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import java.time.DayOfWeek;
import java.util.List;

public interface WorkingHoursRepository extends JpaRepository<WorkingHours, Long> {

    List<WorkingHours> findByDoctorId(Long doctorId);

    List<WorkingHours> findByDoctorIdAndDayOfWeekOrderByStartTimeAsc(Long doctorId, DayOfWeek dayOfWeek);

    /** Bulk delete in one statement (deleteBy... derived queries would load every row first). */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from WorkingHours w where w.doctorId = :doctorId")
    void deleteAllForDoctor(Long doctorId);
}
