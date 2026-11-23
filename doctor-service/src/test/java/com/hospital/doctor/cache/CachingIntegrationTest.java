package com.hospital.doctor.cache;

import com.hospital.doctor.dto.DepartmentRequest;
import com.hospital.doctor.dto.DoctorRequest;
import com.hospital.doctor.dto.LeaveRequest;
import com.hospital.doctor.dto.WorkingHoursEntry;
import com.hospital.doctor.dto.WorkingHoursRequest;
import com.hospital.doctor.repository.DepartmentRepository;
import com.hospital.doctor.repository.WorkingHoursRepository;
import com.hospital.doctor.service.DepartmentService;
import com.hospital.doctor.service.DoctorService;
import com.hospital.doctor.service.ScheduleService;
import com.hospital.doctor.service.SlotService;
import com.hospital.doctor.support.TestData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Proves @Cacheable really skips the database, and @CacheEvict really forces a reload, by
 * counting calls on spied repositories. (Uses the in-memory cache of the test profile; the same
 * annotations drive Redis in docker/k8s.)
 */
@SpringBootTest
@ActiveProfiles("test")
class CachingIntegrationTest {

    @MockitoSpyBean
    private WorkingHoursRepository workingHoursRepository;
    @MockitoSpyBean
    private DepartmentRepository departmentRepository;

    @Autowired
    private DepartmentService departmentService;
    @Autowired
    private DoctorService doctorService;
    @Autowired
    private ScheduleService scheduleService;
    @Autowired
    private SlotService slotService;
    @Autowired
    private TestData testData;

    private long doctorId;
    private final LocalDate monday = TestData.next(DayOfWeek.MONDAY);

    @BeforeEach
    void setUp() {
        testData.reset();
        long department = departmentService.create(new DepartmentRequest("Cardiology", null)).id();
        doctorId = doctorService.create(new DoctorRequest(null, department, "Anil", "Mehta", "Cardiology",
                "a@h.example", "+911140000001", 30, true)).id();
        scheduleService.replaceWorkingHours(doctorId, new WorkingHoursRequest(
                List.of(new WorkingHoursEntry(DayOfWeek.MONDAY, LocalTime.of(9, 0), LocalTime.of(12, 0)))));
        clearInvocations(workingHoursRepository, departmentRepository);
    }

    @Test
    void slotsAreServedFromCacheUntilTheScheduleChanges() {
        assertThat(slotService.getSlots(doctorId, monday).slots()).hasSize(6);
        assertThat(slotService.getSlots(doctorId, monday).slots()).hasSize(6);
        verify(workingHoursRepository, times(1)).findByDoctorIdAndDayOfWeekOrderByStartTimeAsc(anyLong(), any());

        scheduleService.addLeave(doctorId, new LeaveRequest(monday, "Conference"));   // evicts "slots"

        assertThat(slotService.getSlots(doctorId, monday).onLeave()).isTrue();
        assertThat(slotService.getSlots(doctorId, monday.plusWeeks(1)).slots()).hasSize(6);
        verify(workingHoursRepository, times(2)).findByDoctorIdAndDayOfWeekOrderByStartTimeAsc(anyLong(), any());
    }

    @Test
    void departmentListIsCachedAndEvictedOnWrite() {
        departmentService.findAll();
        departmentService.findAll();
        verify(departmentRepository, times(1)).findAllByOrderByNameAsc();

        departmentService.create(new DepartmentRequest("Paediatrics", null));

        assertThat(departmentService.findAll()).hasSize(2);
        verify(departmentRepository, times(2)).findAllByOrderByNameAsc();
    }
}
