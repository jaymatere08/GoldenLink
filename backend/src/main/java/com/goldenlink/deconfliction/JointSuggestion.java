package com.goldenlink.deconfliction;

import java.util.ArrayList;
import java.util.List;

/** "Suggested swap" card: independent vs joint-optimal assignment across incidents. */
public class JointSuggestion {
    public record Row(String incidentId, String profile, String planId, String ambulanceId, String hospitalId,
                      String hospitalName, double etaP50, double etaP90, double reliability, boolean feasible) {}

    public String id, resourceId, reason;
    public double createdAt;
    public List<String> incidentIds = new ArrayList<>();
    public List<Row> current = new ArrayList<>();
    public List<Row> suggested = new ArrayList<>();
    public double currentMaxEtaP90, suggestedMaxEtaP90, suggestedMinReliability;
    public int combinationsEvaluated;
    public long solveMillis;
    public boolean budgetExceeded;
}
