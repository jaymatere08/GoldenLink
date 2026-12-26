package com.goldenlink.incident;

import com.goldenlink.goldenhour.UrgencyProfile;
import com.goldenlink.planner.PlanCandidate;

import java.util.*;

public class Incident {
    public enum State { REPORTED, CLAIMED, VERIFIED, DISPATCHED, ON_SCENE, TRANSPORTING, AT_HOSPITAL, HANDOVER, CLOSED }

    public record Event(double t, String type, String actor, String message, Map<String, Object> evidence) {}

    public String id;
    public int seq;
    public State state = State.REPORTED;
    public double createdAt;
    public String description;
    public int victims = 1;
    public String reporterKey;

    // location
    public double lat, lon, accuracyM, snapDistanceM;
    /** Where the routable road network meets this pin (routes end here; the map draws a dashed last bit to lat/lon). */
    public double roadLat, roadLon;
    /** Gap between the routable road and the exact pin, covered slowly (lane / on foot with a stretcher, ~10 km/h). */
    public double lastMileSeconds() { return Math.min(snapDistanceM, 800) / 2.8; }
    public int node;
    public String locationSource, chainageLabel;
    public List<String> locationFlags = new ArrayList<>();

    // operator review (S4)
    public String operator;
    public UrgencyProfile profile = UrgencyProfile.STANDARD;
    public List<String> capabilities = new ArrayList<>(List.of("TRAUMA"));

    // planning
    public int planRound = 0;
    public List<PlanCandidate> ranking = new ArrayList<>();
    /** Full evaluated pool (used by the joint solver); not serialised. */
    public transient List<PlanCandidate> pool = new ArrayList<>();
    public PlanCandidate active;
    public PlanCandidate backupAmbulanceFail, backupHospitalDecline;
    public double lastPlannedAt = -1, lastUrgencyReplanAt = -1, lastReliabilityCheckAt = -1;
    public double reliabilityAtConfirm, etaAtConfirm, currentReliability, projectedHandover;
    public boolean disrupted;
    public String disruptionReason;

    // hospital request
    public String requestId;

    // golden hour
    public double fractionRemaining = 1, urgency = 1;
    public String zone = "GREEN";
    public double exceededAt = -1;
    public boolean r13Fired, r14Fired;
    public int urgencyReplans, eventReplans;

    // closure
    public double onSceneAt = -1, transportAt = -1, arrivedAt = -1, handoverAt = -1, closedAt = -1;
    public Boolean goldenMet;

    public List<Event> timeline = new ArrayList<>();

    public void log(double t, String type, String actor, String message) {
        timeline.add(new Event(t, type, actor, message, null));
    }

    public void log(double t, String type, String actor, String message, Map<String, Object> evidence) {
        timeline.add(new Event(t, type, actor, message, evidence));
    }

    public boolean isOpen() { return state != State.CLOSED; }

    public boolean beforeDispatch() { return state.ordinal() < State.DISPATCHED.ordinal(); }

    public boolean inTransit() {
        return state == State.DISPATCHED || state == State.ON_SCENE || state == State.TRANSPORTING;
    }

    public double target() { return profile.targetSeconds; }
}
