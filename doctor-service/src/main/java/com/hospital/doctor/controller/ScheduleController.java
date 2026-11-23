package com.hospital.doctor.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import com.hospital.doctor.dto.LeaveRequest;
import com.hospital.doctor.dto.LeaveResponse;
import com.hospital.doctor.dto.WorkingHoursEntry;
import com.hospital.doctor.dto.WorkingHoursRequest;
import com.hospital.doctor.service.ScheduleService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Working hours: ADMIN manages them. Leave: ADMIN, or the doctor themself
 * ({@code @doctorSecurity.isSelf} compares doctor.user_id with the JWT subject).
 */
@RestController
@RequestMapping("/api/doctors/{id}")
@Tag(name = "Schedule", description = "Working hours (ADMIN) and leave (ADMIN or the doctor)")
public class ScheduleController {

    private static final String ADMIN_OR_SELF =
            "hasRole('ADMIN') or (hasRole('DOCTOR') and @doctorSecurity.isSelf(#id, authentication))";

    private final ScheduleService scheduleService;

    public ScheduleController(ScheduleService scheduleService) {
        this.scheduleService = scheduleService;
    }

    @GetMapping("/working-hours")
    public List<WorkingHoursEntry> workingHours(@PathVariable Long id) {
        return scheduleService.getWorkingHours(id);
    }

    @PutMapping("/working-hours")
    @PreAuthorize("hasRole('ADMIN')")
    public List<WorkingHoursEntry> replaceWorkingHours(@PathVariable Long id,
                                                       @Valid @RequestBody WorkingHoursRequest request) {
        return scheduleService.replaceWorkingHours(id, request);
    }

    @GetMapping("/leaves")
    @PreAuthorize(ADMIN_OR_SELF)
    public List<LeaveResponse> leaves(@PathVariable Long id) {
        return scheduleService.getUpcomingLeaves(id);
    }

    @PostMapping("/leaves")
    @PreAuthorize(ADMIN_OR_SELF)
    public ResponseEntity<LeaveResponse> addLeave(@PathVariable Long id, @Valid @RequestBody LeaveRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(scheduleService.addLeave(id, request));
    }

    @DeleteMapping("/leaves/{leaveId}")
    @PreAuthorize(ADMIN_OR_SELF)
    public ResponseEntity<Void> deleteLeave(@PathVariable Long id, @PathVariable Long leaveId) {
        scheduleService.deleteLeave(id, leaveId);
        return ResponseEntity.noContent().build();
    }
}
