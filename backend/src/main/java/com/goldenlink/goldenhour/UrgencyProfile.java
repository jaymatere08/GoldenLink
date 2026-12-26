package com.goldenlink.goldenhour;

/** Operator-selected urgency profile (from a checklist — GoldenLink makes no clinical decision). */
public enum UrgencyProfile {
    PLATINUM_10(600, "Platinum", "Cardiac arrest / severe haemorrhage suspected"),
    GOLDEN_60(3600, "Golden Hour", "Major trauma, head or internal injuries"),
    STANDARD(2400, "Standard", "Other cases");

    public final int targetSeconds;
    public final String label, rationale;

    UrgencyProfile(int targetSeconds, String label, String rationale) {
        this.targetSeconds = targetSeconds;
        this.label = label;
        this.rationale = rationale;
    }
}
