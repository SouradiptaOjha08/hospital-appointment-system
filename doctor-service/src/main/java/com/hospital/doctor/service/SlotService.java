package com.hospital.doctor.service;

import com.hospital.doctor.cache.CacheNames;
import com.hospital.doctor.dto.DaySlotsResponse;
import com.hospital.doctor.dto.SlotResponse;
import com.hospital.doctor.dto.WorkingHoursEntry;
import com.hospital.doctor.entity.Doctor;
import com.hospital.doctor.repository.DoctorLeaveRepository;
import com.hospital.doctor.repository.WorkingHoursRepository;
import com.hospital.doctor.schedule.SlotGenerator;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

/** Slots offered by a doctor's schedule on a given day. Cached per doctor and date. */
@Service
public class SlotService {

    private final DoctorService doctorService;
    private final WorkingHoursRepository workingHoursRepository;
    private final DoctorLeaveRepository leaveRepository;

    public SlotService(DoctorService doctorService, WorkingHoursRepository workingHoursRepository,
                       DoctorLeaveRepository leaveRepository) {
        this.doctorService = doctorService;
        this.workingHoursRepository = workingHoursRepository;
        this.leaveRepository = leaveRepository;
    }

    @Cacheable(cacheNames = CacheNames.SLOTS, key = "#doctorId + ':' + #date")
    @Transactional(readOnly = true)
    public DaySlotsResponse getSlots(Long doctorId, LocalDate date) {
        Doctor doctor = doctorService.findEntity(doctorId);
        int length = doctor.getSlotLengthMinutes();
        if (!doctor.isActive()) {
            return new DaySlotsResponse(doctorId, date, length, false, false, List.of());
        }
        if (leaveRepository.existsByDoctorIdAndLeaveDate(doctorId, date)) {
            return new DaySlotsResponse(doctorId, date, length, true, true, List.of());
        }
        List<WorkingHoursEntry> windows = workingHoursRepository
                .findByDoctorIdAndDayOfWeekOrderByStartTimeAsc(doctorId, date.getDayOfWeek()).stream()
                .map(WorkingHoursEntry::from).toList();
        List<SlotResponse> slots = SlotGenerator.generate(date, windows, length);
        return new DaySlotsResponse(doctorId, date, length, true, false, slots);
    }
}
