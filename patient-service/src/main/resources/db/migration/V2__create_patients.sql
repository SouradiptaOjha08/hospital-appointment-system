-- Patient profiles. user_id points to auth_db.users.id (other database: no FK possible).
CREATE TABLE patients (
    id                      BIGINT       NOT NULL AUTO_INCREMENT,
    user_id                 BIGINT       NOT NULL,
    first_name              VARCHAR(100) NOT NULL,
    last_name               VARCHAR(100) NOT NULL,
    date_of_birth           DATE         NOT NULL,
    gender                  VARCHAR(10)  NOT NULL,
    phone                   VARCHAR(20)  NOT NULL,
    email                   VARCHAR(255) NOT NULL,
    blood_group             VARCHAR(15),
    emergency_contact_name  VARCHAR(100),
    emergency_contact_phone VARCHAR(20),
    version                 BIGINT       NOT NULL DEFAULT 0,
    created_at              DATETIME(6)  NOT NULL,
    updated_at              DATETIME(6)  NOT NULL,
    created_by              VARCHAR(100),
    updated_by              VARCHAR(100),
    CONSTRAINT pk_patients PRIMARY KEY (id),
    CONSTRAINT uk_patients_user_id UNIQUE (user_id),
    CONSTRAINT ck_patients_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER'))
);

-- Admin search sorts and filters by name
CREATE INDEX idx_patients_last_name ON patients (last_name);
