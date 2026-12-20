CREATE TABLE IF NOT EXISTS hospitals (
    id VARCHAR(16) PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    acceptance_baseline DOUBLE NOT NULL,
    trauma_ready BOOLEAN DEFAULT TRUE,
    ct_ready BOOLEAN DEFAULT TRUE,
    blood_bank_ready BOOLEAN DEFAULT TRUE,
    neuro_ready BOOLEAN DEFAULT FALSE,
    icu_ready BOOLEAN DEFAULT TRUE,
    last_confirmed_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS hospital_trust_scores (
    hospital_id VARCHAR(16) PRIMARY KEY,
    cases_evaluated INT NOT NULL,
    acceptance_rate DOUBLE NOT NULL,
    avg_ack_time_sec DOUBLE NOT NULL,
    readiness_freshness_rate DOUBLE NOT NULL,
    handover_completion_rate DOUBLE NOT NULL,
    ontime_handover_rate DOUBLE NOT NULL,
    trust_score DOUBLE NOT NULL,
    trust_tier VARCHAR(32) NOT NULL,
    data_source VARCHAR(120) NOT NULL,
    FOREIGN KEY (hospital_id) REFERENCES hospitals(id)
);

CREATE TABLE IF NOT EXISTS ambulances (
    id VARCHAR(16) PRIMARY KEY,
    name VARCHAR(80) NOT NULL,
    base_name VARCHAR(80) NOT NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    reliability DOUBLE NOT NULL,
    status VARCHAR(32) NOT NULL,
    assigned_incident_id VARCHAR(32),
    last_gps_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS incidents (
    id VARCHAR(32) PRIMARY KEY,
    status VARCHAR(32) NOT NULL,
    latitude DOUBLE NOT NULL,
    longitude DOUBLE NOT NULL,
    highway_code VARCHAR(32),
    highway_km INT,
    victims INT NOT NULL,
    unconscious VARCHAR(16) NOT NULL,
    vehicle_type VARCHAR(32) NOT NULL,
    note VARCHAR(500),
    claimed_by VARCHAR(100),
    assigned_ambulance_id VARCHAR(16),
    assigned_hospital_id VARCHAR(16),
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS timeline_events (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    incident_id VARCHAR(32),
    actor VARCHAR(32) NOT NULL,
    message VARCHAR(600) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS dispatch_plans (
    id VARCHAR(32) PRIMARY KEY,
    incident_id VARCHAR(32) NOT NULL,
    ambulance_id VARCHAR(16) NOT NULL,
    hospital_id VARCHAR(16) NOT NULL,
    eta_scene_min DOUBLE NOT NULL,
    eta_hospital_min DOUBLE NOT NULL,
    score DOUBLE NOT NULL,
    trust_score DOUBLE NOT NULL,
    role VARCHAR(24) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS alerts (
    id VARCHAR(32) PRIMARY KEY,
    incident_id VARCHAR(32),
    rule_name VARCHAR(80) NOT NULL,
    severity VARCHAR(16) NOT NULL,
    title VARCHAR(180) NOT NULL,
    evidence VARCHAR(400),
    next_action VARCHAR(260),
    acknowledged BOOLEAN DEFAULT FALSE,
    resolved BOOLEAN DEFAULT FALSE,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
