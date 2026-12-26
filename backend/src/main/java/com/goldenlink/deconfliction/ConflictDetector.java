package com.goldenlink.deconfliction;

import com.goldenlink.core.World;
import com.goldenlink.hospital.Hospital;
import com.goldenlink.hospital.HospitalRegistry;
import com.goldenlink.hospital.HospitalRequest;
import com.goldenlink.incident.Incident;
import com.goldenlink.planner.PlanCandidate;
import org.springframework.stereotype.Service;

import java.util.*;

/**
 * Resource registry + conflict detection (spec §5.2 steps 1–3).
 * Claims are derived from world state on every tick (so they can never drift from the truth):
 *   ACTIVE      — confirmed assignment of an open incident (ambulance) / pending|accepted request (hospital)
 *   CONSIDERING — top-3 ranked plans and contingency entries of undispatched incidents
 */
@Service
public class ConflictDetector {
    private final World world;
    private final HospitalRegistry hospitals;

    public ConflictDetector(World world, HospitalRegistry hospitals) {
        this.world = world;
        this.hospitals = hospitals;
    }

    public record Claim(String resourceType, String resourceId, String incidentId, String planId, String state, int rank) {}

    public List<Claim> registry() {
        List<Claim> out = new ArrayList<>();
        for (Incident inc : world.openIncidents()) {
            if (inc.active != null && !inc.beforeDispatch() && inc.state != Incident.State.HANDOVER) {
                out.add(new Claim("AMBULANCE", inc.active.ambulanceId, inc.id, inc.active.id, "ACTIVE", 0));
            }
            if (inc.beforeDispatch()) {
                for (int i = 0; i < Math.min(3, inc.ranking.size()); i++) {
                    PlanCandidate c = inc.ranking.get(i);
                    out.add(new Claim("AMBULANCE", c.ambulanceId, inc.id, c.id, "CONSIDERING", i + 1));
                    out.add(new Claim("HOSPITAL", c.hospitalId, inc.id, c.id, "CONSIDERING", i + 1));
                }
            }
            if (inc.backupAmbulanceFail != null)
                out.add(new Claim("AMBULANCE", inc.backupAmbulanceFail.ambulanceId, inc.id, inc.backupAmbulanceFail.id, "CONTINGENCY", 9));
        }
        for (HospitalRequest r : world.requests.values()) {
            if (r.status.equals("PENDING") || r.status.equals("ACCEPTED")) {
                Incident inc = world.incidents.get(r.incidentId);
                if (inc != null && inc.isOpen() && inc.state.ordinal() < Incident.State.HANDOVER.ordinal())
                    out.add(new Claim("HOSPITAL", r.hospitalId, r.incidentId, r.id, "ACTIVE", 0));
            }
        }
        return out;
    }

    /** Conflicts for every undispatched incident's top-3 plans. Also tags the plans. */
    public List<Conflict> detectAll() {
        List<Claim> reg = registry();
        List<Conflict> out = new ArrayList<>();
        for (Incident inc : world.openIncidents()) {
            for (PlanCandidate c : inc.ranking) c.conflicts.clear();
            if (!inc.beforeDispatch()) continue;
            for (int i = 0; i < Math.min(3, inc.ranking.size()); i++) out.addAll(detect(inc, inc.ranking.get(i), i + 1, reg));
        }
        return out;
    }

    public List<Conflict> detect(Incident inc, PlanCandidate plan, int rank, List<Claim> reg) {
        List<Conflict> out = new ArrayList<>();
        // ---- ambulance contention
        List<Claim> amb = reg.stream().filter(c -> c.resourceType().equals("AMBULANCE")
                && c.resourceId().equals(plan.ambulanceId) && !c.incidentId().equals(inc.id)).toList();
        if (!amb.isEmpty()) {
            boolean active = amb.stream().anyMatch(c -> c.state().equals("ACTIVE"));
            boolean primary = amb.stream().anyMatch(c -> c.state().equals("CONSIDERING") && c.rank() == 1);
            String sev = active ? "CRITICAL" : (primary && rank == 1) ? "WARNING" : "INFO";
            List<String> others = amb.stream().map(Claim::incidentId).distinct().toList();
            String msg = active
                    ? "Ambulance " + plan.ambulanceId + " is already dispatched to #" + String.join(", #", others) + " — confirming will fail"
                    : "Ambulance " + plan.ambulanceId + " also needed by #" + String.join(", #", others)
                    + (primary ? " (their primary)" : " (their backup)");
            plan.conflicts.add(msg);
            out.add(new Conflict("AMB-" + plan.ambulanceId + "-" + inc.id + "-" + rank, "AMBULANCE_CONTENTION",
                    plan.ambulanceId, inc.id, others, sev, rank, plan.id, msg));
        }
        // ---- hospital overload
        Hospital h = hospitals.get(plan.hospitalId);
        List<Claim> hosp = reg.stream().filter(c -> c.resourceType().equals("HOSPITAL")
                && c.resourceId().equals(plan.hospitalId) && !c.incidentId().equals(inc.id)).toList();
        long activeLoad = hosp.stream().filter(c -> c.state().equals("ACTIVE")).map(Claim::incidentId).distinct().count();
        boolean primaryHosp = hosp.stream().anyMatch(c -> c.state().equals("CONSIDERING") && c.rank() == 1);
        if (activeLoad >= h.simultaneousCapacity || (primaryHosp && rank == 1 && h.simultaneousCapacity == 1)) {
            List<String> others = hosp.stream().map(Claim::incidentId).distinct().toList();
            String sev = activeLoad >= h.simultaneousCapacity ? "WARNING" : "INFO";
            String msg = activeLoad >= h.simultaneousCapacity
                    ? h.name + " at capacity: " + activeLoad + "/" + h.simultaneousCapacity + " active cases (#" + String.join(", #", others) + ")"
                    : h.name + " is also the first choice of #" + String.join(", #", others) + " (capacity " + h.simultaneousCapacity + ")";
            plan.conflicts.add(msg);
            out.add(new Conflict("HOS-" + plan.hospitalId + "-" + inc.id + "-" + rank, "HOSPITAL_OVERLOAD",
                    plan.hospitalId, inc.id, others, sev, rank, plan.id, msg));
        }
        return out;
    }
}
