-- Baseline migration for appointment-service (schema 'appointment_db').
-- Tables are added in later migrations (V2__..., V3__...). Flyway records this
-- version in flyway_schema_history so every environment starts from the same point.
-- Rule: never edit a migration that has been applied; add a new one instead.
SELECT 1;
