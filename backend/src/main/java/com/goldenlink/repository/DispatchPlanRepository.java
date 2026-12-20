package com.goldenlink.repository;

import com.goldenlink.model.DispatchPlan;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface DispatchPlanRepository extends JpaRepository<DispatchPlan, String> {
    List<DispatchPlan> findByIncidentIdOrderByScoreDesc(String incidentId);
}
