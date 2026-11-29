#!/bin/bash
# Runs ONCE, when the MySQL data volume is empty (official image: /docker-entrypoint-initdb.d).
# One schema + one user per service (database-per-service); each user can only touch its own schema.
# Passwords come from the container environment, never from this file:
# Compose: docker-compose.yml <- .env. Kubernetes: the hospital-db Secret (see k8s/base/mysql/statefulset.yaml).
set -euo pipefail

mysql --protocol=socket -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE DATABASE IF NOT EXISTS auth_db;
CREATE USER IF NOT EXISTS 'auth_user'@'%' IDENTIFIED BY '${AUTH_DB_PASSWORD}';
GRANT ALL ON auth_db.* TO 'auth_user'@'%';

CREATE DATABASE IF NOT EXISTS patient_db;
CREATE USER IF NOT EXISTS 'patient_user'@'%' IDENTIFIED BY '${PATIENT_DB_PASSWORD}';
GRANT ALL ON patient_db.* TO 'patient_user'@'%';

CREATE DATABASE IF NOT EXISTS doctor_db;
CREATE USER IF NOT EXISTS 'doctor_user'@'%' IDENTIFIED BY '${DOCTOR_DB_PASSWORD}';
GRANT ALL ON doctor_db.* TO 'doctor_user'@'%';

CREATE DATABASE IF NOT EXISTS appointment_db;
CREATE USER IF NOT EXISTS 'appointment_user'@'%' IDENTIFIED BY '${APPOINTMENT_DB_PASSWORD}';
GRANT ALL ON appointment_db.* TO 'appointment_user'@'%';
SQL
