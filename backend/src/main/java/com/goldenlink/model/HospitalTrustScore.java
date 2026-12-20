package com.goldenlink.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "hospital_trust_scores")
public class HospitalTrustScore {
    @Id
    @Column(name = "hospital_id")
    private String hospitalId;

    @Column(name = "cases_evaluated")
    private int casesEvaluated;

    @Column(name = "acceptance_rate")
    private double acceptanceRate;

    @Column(name = "avg_ack_time_sec")
    private double avgAckTimeSec;

    @Column(name = "readiness_freshness_rate")
    private double readinessFreshnessRate;

    @Column(name = "handover_completion_rate")
    private double handoverCompletionRate;

    @Column(name = "ontime_handover_rate")
    private double ontimeHandoverRate;

    @Column(name = "trust_score")
    private double trustScore;

    @Column(name = "trust_tier")
    private String trustTier;

    @Column(name = "data_source")
    private String dataSource;

    public String getHospitalId() { return hospitalId; }
    public void setHospitalId(String hospitalId) { this.hospitalId = hospitalId; }
    public int getCasesEvaluated() { return casesEvaluated; }
    public void setCasesEvaluated(int casesEvaluated) { this.casesEvaluated = casesEvaluated; }
    public double getAcceptanceRate() { return acceptanceRate; }
    public void setAcceptanceRate(double acceptanceRate) { this.acceptanceRate = acceptanceRate; }
    public double getAvgAckTimeSec() { return avgAckTimeSec; }
    public void setAvgAckTimeSec(double avgAckTimeSec) { this.avgAckTimeSec = avgAckTimeSec; }
    public double getReadinessFreshnessRate() { return readinessFreshnessRate; }
    public void setReadinessFreshnessRate(double readinessFreshnessRate) { this.readinessFreshnessRate = readinessFreshnessRate; }
    public double getHandoverCompletionRate() { return handoverCompletionRate; }
    public void setHandoverCompletionRate(double handoverCompletionRate) { this.handoverCompletionRate = handoverCompletionRate; }
    public double getOntimeHandoverRate() { return ontimeHandoverRate; }
    public void setOntimeHandoverRate(double ontimeHandoverRate) { this.ontimeHandoverRate = ontimeHandoverRate; }
    public double getTrustScore() { return trustScore; }
    public void setTrustScore(double trustScore) { this.trustScore = trustScore; }
    public String getTrustTier() { return trustTier; }
    public void setTrustTier(String trustTier) { this.trustTier = trustTier; }
    public String getDataSource() { return dataSource; }
    public void setDataSource(String dataSource) { this.dataSource = dataSource; }
}
