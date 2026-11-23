package com.hospital.doctor.dto;

import com.hospital.doctor.entity.Doctor;

public record DoctorResponse(
        Long id,
        Long userId,
        Long departmentId,
        String departmentName,
        String firstName,
        String lastName,
        String specialization,
        String email,
        String phone,
        int slotLengthMinutes,
        boolean active) {

    /** Must be called inside a transaction (or with the department already fetched). */
    public static DoctorResponse from(Doctor d) {
        return new DoctorResponse(d.getId(), d.getUserId(), d.getDepartment().getId(), d.getDepartment().getName(),
                d.getFirstName(), d.getLastName(), d.getSpecialization(), d.getEmail(), d.getPhone(),
                d.getSlotLengthMinutes(), d.isActive());
    }
}
