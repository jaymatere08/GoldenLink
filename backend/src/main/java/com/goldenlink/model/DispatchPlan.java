package com.goldenlink.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "dispatch_plans")
public class DispatchPlan {
    @Id
    private String id;

    @Column(name = "incident_id")
    private String incidentId;

    @Column(name = "ambulance_id")
    private String ambulanceId;

    @Column(name = "hospital_id")
    private String hospitalId;

    @Column(name = "eta_scene_min")
    private double etaSceneMin;

    @Column(name = "eta_hospital_min")
    private double etaHospitalMin;

    private double score;

    @Column(name = "trust_score")
    private double trustScore;

    private String role;

    @Column(name = "created_at")
    private Instant createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getIncidentId() { return incidentId; }
    public void setIncidentId(String incidentId) { this.incidentId = incidentId; }
    public String getAmbulanceId() { return ambulanceId; }
    public void setAmbulanceId(String ambulanceId) { this.ambulanceId = ambulanceId; }
    public String getHospitalId() { return hospitalId; }
    public void setHospitalId(String hospitalId) { this.hospitalId = hospitalId; }
    public double getEtaSceneMin() { return etaSceneMin; }
    public void setEtaSceneMin(double etaSceneMin) { this.etaSceneMin = etaSceneMin; }
    public double getEtaHospitalMin() { return etaHospitalMin; }
    public void setEtaHospitalMin(double etaHospitalMin) { this.etaHospitalMin = etaHospitalMin; }
    public double getScore() { return score; }
    public void setScore(double score) { this.score = score; }
    public double getTrustScore() { return trustScore; }
    public void setTrustScore(double trustScore) { this.trustScore = trustScore; }
    public String getRole() { return role; }
    public void setRole(String role) { this.role = role; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
