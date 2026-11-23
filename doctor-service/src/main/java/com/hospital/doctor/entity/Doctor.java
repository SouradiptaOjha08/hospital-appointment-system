package com.hospital.doctor.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * A doctor. {@code userId} links to the DOCTOR login in auth-service (optional: a doctor can be
 * created before their login exists). {@code slotLengthMinutes} drives slot generation.
 */
@Entity
@Table(name = "doctors")
public class Doctor extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", unique = true)
    private Long userId;

    /** LAZY: list queries fetch it explicitly with an entity graph (avoids N+1 selects). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @Column(name = "first_name", nullable = false, length = 100)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = 100)
    private String lastName;

    @Column(nullable = false, length = 100)
    private String specialization;

    @Column(nullable = false)
    private String email;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(name = "slot_length_minutes", nullable = false)
    private int slotLengthMinutes;

    @Column(nullable = false)
    private boolean active = true;

    protected Doctor() {
        // for JPA
    }

    public Doctor(Long userId) {
        this.userId = userId;
    }

    public void updateDetails(Department department, String firstName, String lastName, String specialization,
                              String email, String phone, int slotLengthMinutes, boolean active) {
        this.department = department;
        this.firstName = firstName;
        this.lastName = lastName;
        this.specialization = specialization;
        this.email = email;
        this.phone = phone;
        this.slotLengthMinutes = slotLengthMinutes;
        this.active = active;
    }

    public void linkUser(Long userId) {
        this.userId = userId;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public Department getDepartment() {
        return department;
    }

    public String getFirstName() {
        return firstName;
    }

    public String getLastName() {
        return lastName;
    }

    public String getSpecialization() {
        return specialization;
    }

    public String getEmail() {
        return email;
    }

    public String getPhone() {
        return phone;
    }

    public int getSlotLengthMinutes() {
        return slotLengthMinutes;
    }

    public boolean isActive() {
        return active;
    }
}
