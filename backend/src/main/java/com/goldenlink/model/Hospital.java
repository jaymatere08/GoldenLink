package com.goldenlink.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "hospitals")
public class Hospital {
    @Id
    private String id;

    private String name;
    private double latitude;
    private double longitude;

    @Column(name = "acceptance_baseline")
    private double acceptanceBaseline;

    @Column(name = "trauma_ready")
    private boolean traumaReady;

    @Column(name = "ct_ready")
    private boolean ctReady;

    @Column(name = "blood_bank_ready")
    private boolean bloodBankReady;

    @Column(name = "neuro_ready")
    private boolean neuroReady;

    @Column(name = "icu_ready")
    private boolean icuReady;

    @Column(name = "last_confirmed_at")
    private Instant lastConfirmedAt;

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public double getLatitude() { return latitude; }
    public void setLatitude(double latitude) { this.latitude = latitude; }
    public double getLongitude() { return longitude; }
    public void setLongitude(double longitude) { this.longitude = longitude; }
    public double getAcceptanceBaseline() { return acceptanceBaseline; }
    public void setAcceptanceBaseline(double acceptanceBaseline) { this.acceptanceBaseline = acceptanceBaseline; }
    public boolean isTraumaReady() { return traumaReady; }
    public void setTraumaReady(boolean traumaReady) { this.traumaReady = traumaReady; }
    public boolean isCtReady() { return ctReady; }
    public void setCtReady(boolean ctReady) { this.ctReady = ctReady; }
    public boolean isBloodBankReady() { return bloodBankReady; }
    public void setBloodBankReady(boolean bloodBankReady) { this.bloodBankReady = bloodBankReady; }
    public boolean isNeuroReady() { return neuroReady; }
    public void setNeuroReady(boolean neuroReady) { this.neuroReady = neuroReady; }
    public boolean isIcuReady() { return icuReady; }
    public void setIcuReady(boolean icuReady) { this.icuReady = icuReady; }
    public Instant getLastConfirmedAt() { return lastConfirmedAt; }
    public void setLastConfirmedAt(Instant lastConfirmedAt) { this.lastConfirmedAt = lastConfirmedAt; }
}
