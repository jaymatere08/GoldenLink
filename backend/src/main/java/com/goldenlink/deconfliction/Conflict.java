package com.goldenlink.deconfliction;

import java.util.List;

/** A cross-incident resource conflict as seen from one incident's ranked plan. */
public record Conflict(String id, String type, String resourceId, String incidentId, List<String> otherIncidents,
                       String severity, int planRank, String planId, String message) {
}
