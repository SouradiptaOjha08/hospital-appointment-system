-- DEMO DATA for local / docker / k8s-dev only (never loaded in prod or in tests).
-- Repeatable migration (R__): runs after all versioned migrations and again whenever this file
-- changes. INSERT IGNORE skips rows that already exist, so re-running is safe.
-- Fixed ids are used because patient-service and doctor-service seeds refer to them.
--
-- Dev-only passwords (BCrypt cost 10):
--   admin                         Admin@123
--   priya, rahul (patients)       Patient@123
--   dr.mehta ... dr.nair (doctors) Doctor@123
INSERT IGNORE INTO users (id, username, email, password_hash, role, enabled, version, created_at, updated_at, created_by, updated_by) VALUES
 (1, 'admin',    'admin@hospital.example',    '$2a$10$gCZ.WOhP8PmSZw0W7U2iq..j04ddhbW0vRJF4yikFF1PwC8lxMo.G', 'ADMIN',   TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 'priya',    'priya.sharma@example.com',  '$2a$10$yGW0gIxfIAjzmhq9Qhw.R.0n3zXXCmHhED/fWXO0BGOkroJYlFpIO', 'PATIENT', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (3, 'rahul',    'rahul.verma@example.com',   '$2a$10$yGW0gIxfIAjzmhq9Qhw.R.0n3zXXCmHhED/fWXO0BGOkroJYlFpIO', 'PATIENT', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (4, 'dr.mehta', 'anil.mehta@hospital.example',  '$2a$10$Z8oeFgnmzmv0lsnO3L1zV.kc587l5.xfmWw1sQXUolECE1./D22SS', 'DOCTOR', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (5, 'dr.iyer',  'sneha.iyer@hospital.example',  '$2a$10$Z8oeFgnmzmv0lsnO3L1zV.kc587l5.xfmWw1sQXUolECE1./D22SS', 'DOCTOR', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (6, 'dr.kumar', 'rajesh.kumar@hospital.example','$2a$10$Z8oeFgnmzmv0lsnO3L1zV.kc587l5.xfmWw1sQXUolECE1./D22SS', 'DOCTOR', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (7, 'dr.rao',   'kavita.rao@hospital.example',  '$2a$10$Z8oeFgnmzmv0lsnO3L1zV.kc587l5.xfmWw1sQXUolECE1./D22SS', 'DOCTOR', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (8, 'dr.nair',  'arjun.nair@hospital.example',  '$2a$10$Z8oeFgnmzmv0lsnO3L1zV.kc587l5.xfmWw1sQXUolECE1./D22SS', 'DOCTOR', TRUE, 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system');
