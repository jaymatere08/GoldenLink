package com.goldenlink.hospital;

import java.util.List;

/** A request from an incident plan to a hospital (S9). Status: PENDING, ACCEPTED, DECLINED, NO_RESPONSE, CANCELLED. */
public class HospitalRequest {
    public String id, incidentId, hospitalId, status = "PENDING", respondedBy;
    public List<String> capabilities;
    public double sentAt, respondedAt = -1;
    /** Simulator: when it will respond (-1 = never) and what it will answer. Hidden from UI. */
    public transient double simRespondAt;
    public transient boolean simAccept;
    public boolean reconfirmCt;
}
