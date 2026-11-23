-- Appointments and idempotency keys (schema appointment_db).
-- patient_id / doctor_id (+ their *_user_id) refer to other services' databases: no foreign keys.
CREATE TABLE appointments (
    id                  BIGINT       NOT NULL AUTO_INCREMENT,
    patient_id          BIGINT       NOT NULL,
    patient_user_id     BIGINT       NOT NULL,
    doctor_id           BIGINT       NOT NULL,
    doctor_user_id      BIGINT,
    slot_start          DATETIME     NOT NULL,
    slot_end            DATETIME     NOT NULL,
    status              VARCHAR(20)  NOT NULL,
    -- 1 while the appointment holds the slot, NULL once cancelled (never 0): see uk below
    active_slot         BOOLEAN,
    reason              VARCHAR(500),
    cancellation_reason VARCHAR(500),
    rescheduled_from_id BIGINT,
    version             BIGINT       NOT NULL DEFAULT 0,
    created_at          DATETIME(6)  NOT NULL,
    updated_at          DATETIME(6)  NOT NULL,
    created_by          VARCHAR(100),
    updated_by          VARCHAR(100),
    CONSTRAINT pk_appointments PRIMARY KEY (id),
    -- THE double-booking guard. NULLs never collide in a unique index, so cancelled rows are ignored.
    CONSTRAINT uk_appointments_doctor_slot UNIQUE (doctor_id, slot_start, active_slot),
    CONSTRAINT ck_appointments_status CHECK (status IN ('BOOKED', 'CONFIRMED', 'COMPLETED', 'CANCELLED', 'NO_SHOW')),
    CONSTRAINT ck_appointments_active_slot CHECK (active_slot IS NULL OR active_slot = TRUE),
    CONSTRAINT ck_appointments_range CHECK (slot_end > slot_start)
);

-- "my appointments", overlap check and the doctor's day view
CREATE INDEX idx_appointments_patient_start ON appointments (patient_id, slot_start);
CREATE INDEX idx_appointments_patient_user ON appointments (patient_user_id, slot_start);
CREATE INDEX idx_appointments_doctor_user ON appointments (doctor_user_id, slot_start);

CREATE TABLE idempotency_keys (
    id              BIGINT       NOT NULL AUTO_INCREMENT,
    idempotency_key VARCHAR(100) NOT NULL,
    user_id         BIGINT       NOT NULL,
    request_hash    VARCHAR(64)  NOT NULL,
    appointment_id  BIGINT,
    version         BIGINT       NOT NULL DEFAULT 0,
    created_at      DATETIME(6)  NOT NULL,
    updated_at      DATETIME(6)  NOT NULL,
    created_by      VARCHAR(100),
    updated_by      VARCHAR(100),
    CONSTRAINT pk_idempotency_keys PRIMARY KEY (id),
    CONSTRAINT uk_idempotency_key_user UNIQUE (idempotency_key, user_id)
);
CREATE INDEX idx_idempotency_created ON idempotency_keys (created_at);
