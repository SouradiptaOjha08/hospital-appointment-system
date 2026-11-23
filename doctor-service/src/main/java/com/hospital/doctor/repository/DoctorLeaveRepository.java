package com.hospital.doctor.repository;

import com.hospital.doctor.entity.DoctorLeave;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface DoctorLeaveRepository extends JpaRepository<DoctorLeave, Long> {

    boolean existsByDoctorIdAndLeaveDate(Long doctorId, LocalDate leaveDate);

    List<DoctorLeave> findByDoctorIdAndLeaveDateGreaterThanEqualOrderByLeaveDateAsc(Long doctorId, LocalDate from);

    Optional<DoctorLeave> findByIdAndDoctorId(Long id, Long doctorId);
}
