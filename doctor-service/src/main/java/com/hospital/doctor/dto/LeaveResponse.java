package com.hospital.doctor.dto;

import com.hospital.doctor.entity.DoctorLeave;

import java.time.LocalDate;

public record LeaveResponse(Long id, Long doctorId, LocalDate date, String reason) {

    public static LeaveResponse from(DoctorLeave l) {
        return new LeaveResponse(l.getId(), l.getDoctorId(), l.getLeaveDate(), l.getReason());
    }
}
