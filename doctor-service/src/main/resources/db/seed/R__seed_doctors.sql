-- DEMO DATA (local / docker / k8s-dev only). Repeatable + INSERT IGNORE = safe to re-run.
-- doctors.user_id 4..8 = the DOCTOR logins dr.mehta .. dr.nair in auth-service's seed.
INSERT IGNORE INTO departments (id, name, description, version, created_at, updated_at, created_by, updated_by) VALUES
 (1, 'Cardiology',   'Heart and blood vessels',          0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 'Orthopaedics', 'Bones, joints and muscles',        0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (3, 'Paediatrics',  'Medical care of infants and children', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system');

INSERT IGNORE INTO doctors (id, user_id, department_id, first_name, last_name, specialization, email, phone,
                            slot_length_minutes, active, version, created_at, updated_at, created_by, updated_by) VALUES
 (1, 4, 1, 'Anil',   'Mehta', 'Interventional Cardiology', 'anil.mehta@hospital.example',   '+911140000001', 30, TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 5, 1, 'Sneha',  'Iyer',  'Electrophysiology',         'sneha.iyer@hospital.example',   '+911140000002', 15, TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (3, 6, 2, 'Rajesh', 'Kumar', 'Joint Replacement',         'rajesh.kumar@hospital.example', '+911140000003', 30, TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, 7, 3, 'Kavita', 'Rao',   'Neonatology',               'kavita.rao@hospital.example',   '+911140000004', 15, TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 8, 2, 'Arjun',  'Nair',  'Sports Medicine',           'arjun.nair@hospital.example',   '+911140000005', 20, TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system');

-- Weekly schedules (hospital-local time, Asia/Kolkata)
INSERT IGNORE INTO working_hours (doctor_id, day_of_week, start_time, end_time, version, created_at, updated_at, created_by, updated_by) VALUES
 -- Dr Mehta: weekdays, morning and afternoon clinic
 (1, 'MONDAY',    '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'MONDAY',    '14:00', '17:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'TUESDAY',   '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'TUESDAY',   '14:00', '17:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'WEDNESDAY', '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'WEDNESDAY', '14:00', '17:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'THURSDAY',  '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'THURSDAY',  '14:00', '17:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'FRIDAY',    '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (1, 'FRIDAY',    '14:00', '17:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 -- Dr Iyer: Mon/Wed/Fri + Saturday morning
 (2, 'MONDAY',    '10:00', '14:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 'WEDNESDAY', '10:00', '14:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 'FRIDAY',    '10:00', '14:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 'SATURDAY',  '09:00', '12:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 -- Dr Kumar: Tue/Thu + Saturday
 (3, 'TUESDAY',   '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (3, 'THURSDAY',  '09:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (3, 'SATURDAY',  '10:00', '13:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 -- Dr Rao: weekday mornings
 (4, 'MONDAY',    '09:00', '12:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, 'TUESDAY',   '09:00', '12:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, 'WEDNESDAY', '09:00', '12:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, 'THURSDAY',  '09:00', '12:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, 'FRIDAY',    '09:00', '12:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 -- Dr Nair: evening clinic Mon-Sat
 (5, 'MONDAY',    '16:00', '20:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 'TUESDAY',   '16:00', '20:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 'WEDNESDAY', '16:00', '20:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 'THURSDAY',  '16:00', '20:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 'FRIDAY',    '16:00', '20:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 'SATURDAY',  '16:00', '20:00', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system');

-- Leave days relative to the first time the seed runs, so the demo always has an upcoming leave.
INSERT IGNORE INTO doctor_leaves (doctor_id, leave_date, reason, version, created_at, updated_at, created_by, updated_by) VALUES
 (1, CURRENT_DATE + INTERVAL '7' DAY, 'Conference',     0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, CURRENT_DATE + INTERVAL '3' DAY, 'Personal leave', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system');
