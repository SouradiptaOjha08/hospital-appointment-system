package com.hospital.doctor.service;

import com.hospital.doctor.cache.CacheNames;
import com.hospital.doctor.dto.LeaveRequest;
import com.hospital.doctor.dto.LeaveResponse;
import com.hospital.doctor.dto.WorkingHoursEntry;
import com.hospital.doctor.dto.WorkingHoursRequest;
import com.hospital.doctor.entity.DoctorLeave;
import com.hospital.doctor.entity.WorkingHours;
import com.hospital.doctor.exception.BadRequestException;
import com.hospital.doctor.exception.ConflictException;
import com.hospital.doctor.exception.ResourceNotFoundException;
import com.hospital.doctor.repository.DoctorLeaveRepository;
import com.hospital.doctor.repository.WorkingHoursRepository;
import com.hospital.doctor.schedule.WorkingHoursValidator;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;

/**
 * Weekly working hours and leave days. Every write evicts the whole "slots" cache: slots are keyed
 * by doctor AND date, and one schedule change affects every future date of that doctor.
 */
@Service
public class ScheduleService {

    private final WorkingHoursRepository workingHoursRepository;
    private final DoctorLeaveRepository leaveRepository;
    private final DoctorService doctorService;
    private final Clock clock;

    public ScheduleService(WorkingHoursRepository workingHoursRepository, DoctorLeaveRepository leaveRepository,
                           DoctorService doctorService, Clock clock) {
        this.workingHoursRepository = workingHoursRepository;
        this.leaveRepository = leaveRepository;
        this.doctorService = doctorService;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<WorkingHoursEntry> getWorkingHours(Long doctorId) {
        doctorService.findEntity(doctorId);
        return workingHoursRepository.findByDoctorId(doctorId).stream()
                .map(WorkingHoursEntry::from)
                // DayOfWeek's natural order is MONDAY..SUNDAY (the DB column would sort alphabetically)
                .sorted(Comparator.comparing(WorkingHoursEntry::dayOfWeek).thenComparing(WorkingHoursEntry::startTime))
                .toList();
    }

    @CacheEvict(cacheNames = CacheNames.SLOTS, allEntries = true)
    @Transactional
    public List<WorkingHoursEntry> replaceWorkingHours(Long doctorId, WorkingHoursRequest request) {
        doctorService.findEntity(doctorId);
        WorkingHoursValidator.validate(request.entries());
        workingHoursRepository.deleteAllForDoctor(doctorId);
        workingHoursRepository.saveAll(request.entries().stream()
                .map(e -> new WorkingHours(doctorId, e.dayOfWeek(), e.startTime(), e.endTime()))
                .toList());
        return getWorkingHours(doctorId);
    }

    @Transactional(readOnly = true)
    public List<LeaveResponse> getUpcomingLeaves(Long doctorId) {
        doctorService.findEntity(doctorId);
        return leaveRepository.findByDoctorIdAndLeaveDateGreaterThanEqualOrderByLeaveDateAsc(doctorId, today())
                .stream().map(LeaveResponse::from).toList();
    }

    @CacheEvict(cacheNames = CacheNames.SLOTS, allEntries = true)
    @Transactional
    public LeaveResponse addLeave(Long doctorId, LeaveRequest request) {
        doctorService.findEntity(doctorId);
        if (request.date().isBefore(today())) {
            throw new BadRequestException("Leave date must be today or later");
        }
        if (leaveRepository.existsByDoctorIdAndLeaveDate(doctorId, request.date())) {
            throw new ConflictException("Leave already recorded for " + request.date());
        }
        return LeaveResponse.from(leaveRepository.save(new DoctorLeave(doctorId, request.date(), request.reason())));
    }

    @CacheEvict(cacheNames = CacheNames.SLOTS, allEntries = true)
    @Transactional
    public void deleteLeave(Long doctorId, Long leaveId) {
        DoctorLeave leave = leaveRepository.findByIdAndDoctorId(leaveId, doctorId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave " + leaveId + " not found for doctor " + doctorId));
        leaveRepository.delete(leave);
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }
}
