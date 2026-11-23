package com.hospital.doctor.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDate;

/** A full day the doctor does not work. No slots are generated for it. */
@Entity
@Table(name = "doctor_leaves")
public class DoctorLeave extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "doctor_id", nullable = false)
    private Long doctorId;

    @Column(name = "leave_date", nullable = false)
    private LocalDate leaveDate;

    @Column(length = 255)
    private String reason;

    protected DoctorLeave() {
        // for JPA
    }

    public DoctorLeave(Long doctorId, LocalDate leaveDate, String reason) {
        this.doctorId = doctorId;
        this.leaveDate = leaveDate;
        this.reason = reason;
    }

    public Long getId() {
        return id;
    }

    public Long getDoctorId() {
        return doctorId;
    }

    public LocalDate getLeaveDate() {
        return leaveDate;
    }

    public String getReason() {
        return reason;
    }
}
