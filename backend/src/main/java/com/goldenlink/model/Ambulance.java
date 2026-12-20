package com.goldenlink.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "ambulances")
public class Ambulance {
    @Id
    private String id;

    private String name;

    @Column(name = "base_name")
    private String baseName;

    private double latitude;
    private double longitude;
    private double reliability;
    private String status;

    @Column(name = "assigned_incident_id")
    private String assignedIncidentId;

    @Column(name = "last_gps_at")
    private Instant lastGpsAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getBaseName() { return baseName; }
    public void setBaseName(String baseName) { this.baseName = baseName; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public double getReliability() { return reliability; }
    public void setReliability(double reliability) { this.reliability = reliability; }
    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }
    public String getAssignedIncidentId() { return assignedIncidentId; }
    public void setAssignedIncidentId(String assignedIncidentId) { this.assignedIncidentId = assignedIncidentId; }
    public Instant getLastGpsAt() { return lastGpsAt; }
    public void setLastGpsAt(Instant lastGpsAt) { this.lastGpsAt = lastGpsAt; }
}
