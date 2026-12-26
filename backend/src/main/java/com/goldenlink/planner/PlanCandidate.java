package com.goldenlink.planner;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One evaluated (ambulance, hospital) option for an incident. Times are seconds since incident creation. */
public class PlanCandidate {
    public String id, ambulanceId, hospitalId, hospitalName, ambulanceType;
    public int rank;
    public double reliability, pGoldenMet, etaP50, etaP90, etaP10;
    public double legToSceneS, dwellS, legToHospitalS;
    public double score, pAccept, pCap, ambReliability;
    public String confidence;
    public boolean reconfirmCt;
    public List<String> flags = new ArrayList<>();
    public List<String> conflicts = new ArrayList<>();
    public Map<String, Object> evidence;
    public List<double[]> geomToScene, geomToHospital;
}
