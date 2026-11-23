package com.hospital.doctor.cache;

/** Cache names used by @Cacheable/@CacheEvict, in one place so they cannot drift apart. */
public final class CacheNames {

    /** All departments (key 'all'). */
    public static final String DEPARTMENTS = "departments";
    /** Active doctors of one department (key = departmentId). */
    public static final String DEPARTMENT_DOCTORS = "departmentDoctors";
    /** One doctor (key = doctorId). */
    public static final String DOCTOR = "doctor";
    /** Slots of one doctor on one day (key = "doctorId:yyyy-MM-dd"). */
    public static final String SLOTS = "slots";

    private CacheNames() {
    }
}
