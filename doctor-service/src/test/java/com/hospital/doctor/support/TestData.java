package com.hospital.doctor.support;

import com.hospital.doctor.repository.DepartmentRepository;
import com.hospital.doctor.repository.DoctorLeaveRepository;
import com.hospital.doctor.repository.DoctorRepository;
import com.hospital.doctor.repository.WorkingHoursRepository;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;

/** Wipes tables (child tables first, because of foreign keys) and caches between tests. */
@Component
public class TestData {

    public static final ZoneId HOSPITAL_ZONE = ZoneId.of("Asia/Kolkata");

    private final DoctorLeaveRepository leaves;
    private final WorkingHoursRepository hours;
    private final DoctorRepository doctors;
    private final DepartmentRepository departments;
    private final CacheManager cacheManager;

    public TestData(DoctorLeaveRepository leaves, WorkingHoursRepository hours, DoctorRepository doctors,
                    DepartmentRepository departments, CacheManager cacheManager) {
        this.leaves = leaves;
        this.hours = hours;
        this.doctors = doctors;
        this.departments = departments;
        this.cacheManager = cacheManager;
    }

    public void reset() {
        leaves.deleteAllInBatch();
        hours.deleteAllInBatch();
        doctors.deleteAllInBatch();
        departments.deleteAllInBatch();
        cacheManager.getCacheNames().forEach(name -> cacheManager.getCache(name).clear());
    }

    public static LocalDate next(DayOfWeek day) {
        return LocalDate.now(HOSPITAL_ZONE).with(TemporalAdjusters.next(day));
    }
}
