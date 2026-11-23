package com.hospital.doctor.dto;

import com.hospital.doctor.entity.Department;

public record DepartmentResponse(Long id, String name, String description) {

    public static DepartmentResponse from(Department d) {
        return new DepartmentResponse(d.getId(), d.getName(), d.getDescription());
    }
}
