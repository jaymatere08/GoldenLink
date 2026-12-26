package com.goldenlink.pulse;

/** RescuePulse alert. Lifecycle: OPEN → (ACKED) → RESOLVED (auto when the condition clears). */
public class Alert {
    public String key, rule, severity, incidentId, title, message, action, status = "OPEN";
    public double openedAt, updatedAt, resolvedAt = -1;

    public Alert(String key, String rule, String severity, String incidentId, String title, String message, String action, double t) {
        this.key = key;
        this.rule = rule;
        this.severity = severity;
        this.incidentId = incidentId;
        this.title = title;
        this.message = message;
        this.action = action;
        this.openedAt = this.updatedAt = t;
    }
}
