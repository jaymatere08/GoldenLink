package com.goldenlink.hospital;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class Hospital {
    public String id, name, locality, level, phone;
    public double lat, lon;
    public int beds, simultaneousCapacity, node;
    public List<String> capabilities;
    /** Declared capability status (hospital dashboard). */
    public Map<String, Boolean> declared = new LinkedHashMap<>();
    /** Sim-time (s) when declared status was last updated; negative = before scenario start. */
    public double declaredUpdatedAt;

    public boolean has(String cap) { return capabilities.contains(cap); }

    public boolean declaredOk(String cap) { return has(cap) && declared.getOrDefault(cap, false); }
}
