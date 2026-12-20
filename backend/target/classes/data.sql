-- Seeded synthetic Pune prototype data (matches index.html and data/hospital_trust_scores.json)

INSERT INTO hospitals (id, name, latitude, longitude, acceptance_baseline, trauma_ready, ct_ready, blood_bank_ready, neuro_ready, icu_ready)
VALUES
    ('H1', 'Sassoon General Hospital, Pune', 18.5273, 73.8744, 0.92, TRUE, TRUE, TRUE, FALSE, TRUE),
    ('H2', 'Ruby Hall Clinic', 18.5314, 73.8774, 0.90, TRUE, TRUE, TRUE, TRUE, FALSE),
    ('H3', 'Jehangir Hospital', 18.5304, 73.8760, 0.55, TRUE, TRUE, FALSE, FALSE, TRUE),
    ('H4', 'Deenanath Mangeshkar Hospital', 18.5018, 73.8302, 0.94, TRUE, TRUE, TRUE, TRUE, TRUE),
    ('H5', 'Sahyadri Hospital, Deccan', 18.5167, 73.8409, 0.60, TRUE, FALSE, FALSE, FALSE, TRUE),
    ('H6', 'Aditya Birla Memorial Hospital, Chinchwad', 18.6298, 73.7997, 0.85, TRUE, TRUE, TRUE, FALSE, FALSE);

INSERT INTO hospital_trust_scores (hospital_id, cases_evaluated, acceptance_rate, avg_ack_time_sec, readiness_freshness_rate, handover_completion_rate, ontime_handover_rate, trust_score, trust_tier, data_source)
VALUES
    ('H4', 40, 0.900, 26.6, 0.975, 0.972, 0.943, 90.0, 'High', 'data/hospital_history.csv (synthetic, seed 42)'),
    ('H1', 40, 0.900, 34.9, 0.850, 0.972, 0.857, 84.9, 'High', 'data/hospital_history.csv (synthetic, seed 42)'),
    ('H2', 40, 0.925, 27.9, 0.650, 0.865, 0.875, 82.1, 'High', 'data/hospital_history.csv (synthetic, seed 42)'),
    ('H6', 40, 0.850, 40.4, 0.600, 0.882, 0.900, 76.3, 'Medium', 'data/hospital_history.csv (synthetic, seed 42)'),
    ('H3', 40, 0.575, 54.5, 0.775, 0.870, 0.850, 67.5, 'Medium', 'data/hospital_history.csv (synthetic, seed 42)'),
    ('H5', 40, 0.775, 59.4, 0.575, 0.839, 0.615, 65.6, 'Medium', 'data/hospital_history.csv (synthetic, seed 42)');

INSERT INTO ambulances (id, name, base_name, latitude, longitude, reliability, status)
VALUES
    ('A1', 'Ambulance A1', 'Shivajinagar', 18.5308, 73.8475, 0.95, 'available'),
    ('A2', 'Ambulance A2', 'Kothrud', 18.5074, 73.8077, 0.90, 'available'),
    ('A3', 'Ambulance A3', 'Hadapsar', 18.5089, 73.9259, 0.85, 'available'),
    ('A4', 'Ambulance A4', 'Pimpri', 18.6279, 73.8009, 0.92, 'available'),
    ('A5', 'Ambulance A5', 'Katraj', 18.4575, 73.8677, 0.88, 'available');

INSERT INTO timeline_events (incident_id, actor, message)
VALUES
    (NULL, 'system', 'GoldenLink prototype database initialized with 6 Pune hospitals, 5 ambulances, and historical trust scores (synthetic seed 42).');
