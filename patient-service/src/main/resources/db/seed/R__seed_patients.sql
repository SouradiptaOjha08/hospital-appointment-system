-- DEMO DATA (local / docker / k8s-dev only). Repeatable + INSERT IGNORE = safe to re-run.
-- user_id 2 = 'priya', 3 = 'rahul' in auth-service's seed.
INSERT IGNORE INTO patients (id, user_id, first_name, last_name, date_of_birth, gender, phone, email, blood_group,
                             emergency_contact_name, emergency_contact_phone, version, created_at, updated_at,
                             created_by, updated_by) VALUES
 (1, 2, 'Priya', 'Sharma', '1992-04-15', 'FEMALE', '+919876543210', 'priya.sharma@example.com', 'B_POSITIVE',
     'Amit Sharma', '+919876543211', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system'),
 (2, 3, 'Rahul', 'Verma', '1987-11-02', 'MALE', '+919812345678', 'rahul.verma@example.com', 'O_POSITIVE',
     'Sunita Verma', '+919812345679', 0, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6), 'system', 'system');
