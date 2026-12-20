package com.goldenlink.repository;

import com.goldenlink.model.TimelineEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface TimelineEventRepository extends JpaRepository<TimelineEvent, Long> {
    List<TimelineEvent> findAllByOrderByCreatedAtDesc();
    List<TimelineEvent> findByIncidentIdOrderByCreatedAtDesc(String incidentId);
}
