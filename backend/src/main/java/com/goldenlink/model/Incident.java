package com.goldenlink.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "incidents")
public class Incident {
    @Id
    private String id;

    private String status;
    private double latitude;
    private double longitude;

    @Column(name = "highway_code")
    private String highwayCode;

    @Column(name = "highway_km")
    private Integer highwayKm;

    private int victims;
    private String unconscious;

    @Column(name = "vehicle_type")
    private String vehicleType;

    private String note;

    @Column(name = "claimed_by")
    private String claimedBy;

    @Column(name = "assigned_ambulance_id")
    private String assignedAmbulanceId;

    @Column(name = "assigned_hospital_id")
    private String assignedHospitalId;

    @Column(name = "created_at")
    private Instant createdAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public String getHighwayCode() { return highwayCode; }
    public void setHighwayCode(String highwayCode) { this.highwayCode = highwayCode; }
    public Integer getHighwayKm() { return highwayKm; }
    public void setHighwayKm(Integer highwayKm) { this.highwayKm = highwayKm; }
    public int getVictims() { return victims; }
    public void setVictims(int victims) { this.victims = victims; }
    public String getUnconscious() { return unconscious; }
    public void setUnconscious(String unconscious) { this.unconscious = unconscious; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }
    public String getClaimedBy() { return claimedBy; }
    public void setClaimedBy(String claimedBy) { this.claimedBy = claimedBy; }
    public String getAssignedAmbulanceId() { return assignedAmbulanceId; }
    public void setAssignedAmbulanceId(String assignedAmbulanceId) { this.assignedAmbulanceId = assignedAmbulanceId; }
    public String getAssignedHospitalId() { return assignedHospitalId; }
    public void setAssignedHospitalId(String assignedHospitalId) { this.assignedHospitalId = assignedHospitalId; }
    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }
}
