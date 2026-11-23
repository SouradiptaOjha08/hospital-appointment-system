-- Departments, doctors, weekly working hours and leave days (schema doctor_db).
CREATE TABLE departments (
    id          BIGINT       NOT NULL AUTO_INCREMENT,
    name        VARCHAR(100) NOT NULL,
    description VARCHAR(500),
    version     BIGINT       NOT NULL DEFAULT 0,
    created_at  DATETIME(6)  NOT NULL,
    updated_at  DATETIME(6)  NOT NULL,
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100),
    CONSTRAINT pk_departments PRIMARY KEY (id),
    CONSTRAINT uk_departments_name UNIQUE (name)
);

CREATE TABLE doctors (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    user_id             BIGINT,
    department_id       BIGINT       NOT NULL,
    first_name          VARCHAR(100) NOT NULL,
    last_name           VARCHAR(100) NOT NULL,
    specialization      VARCHAR(100) NOT NULL,
    email               VARCHAR(255) NOT NULL,
    phone               VARCHAR(20)  NOT NULL,
    slot_length_minutes INT          NOT NULL,
    active              BOOLEAN      NOT NULL DEFAULT TRUE,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    CONSTRAINT pk_doctors PRIMARY KEY (id),
    CONSTRAINT uk_doctors_user_id UNIQUE (user_id),   -- NULLs allowed many times (doctor without login yet)
    CONSTRAINT fk_doctors_department FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT ck_doctors_slot_length CHECK (slot_length_minutes IN (10, 15, 20, 30, 45, 60))
);
CREATE INDEX idx_doctors_department ON doctors (department_id);

CREATE TABLE working_hours (
    id          BIGINT      NOT NULL AUTO_INCREMENT,
    doctor_id   BIGINT      NOT NULL,
    day_of_week VARCHAR(9)  NOT NULL,
    start_time  TIME        NOT NULL,
    end_time    TIME        NOT NULL,
    version     BIGINT      NOT NULL DEFAULT 0,
    created_at  DATETIME(6) NOT NULL,
    updated_at  DATETIME(6) NOT NULL,
    created_by  VARCHAR(100),
    updated_by  VARCHAR(100),
    CONSTRAINT pk_working_hours PRIMARY KEY (id),
    CONSTRAINT fk_working_hours_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT uk_working_hours UNIQUE (doctor_id, day_of_week, start_time),
    CONSTRAINT ck_working_hours_range CHECK (end_time > start_time)
);

CREATE TABLE doctor_leaves (
    id         BIGINT      NOT NULL AUTO_INCREMENT,
    doctor_id  BIGINT      NOT NULL,
    leave_date DATE        NOT NULL,
    reason     VARCHAR(255),
    version    BIGINT      NOT NULL DEFAULT 0,
    created_at DATETIME(6) NOT NULL,
    updated_at DATETIME(6) NOT NULL,
    created_by VARCHAR(100),
    updated_by VARCHAR(100),
    CONSTRAINT pk_doctor_leaves PRIMARY KEY (id),
    CONSTRAINT fk_doctor_leaves_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT uk_doctor_leaves UNIQUE (doctor_id, leave_date)
);
