package com.goldenlink.service;

import com.goldenlink.model.Alert;
import com.goldenlink.model.TimelineEvent;
import com.goldenlink.repository.AlertRepository;
import com.goldenlink.repository.TimelineEventRepository;
import org.springframework.stereotype.Service;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Manages RescuePulse alerts persisted in H2 and broadcast via SSE. */
@Service
public class RescuePulseService {
    private final AlertRepository alertRepository;
    private final TimelineEventRepository timelineRepository;
    private final LiveEventService liveEventService;

    public RescuePulseService(AlertRepository alertRepository,
                              TimelineEventRepository timelineRepository,
                              LiveEventService liveEventService) {
        this.alertRepository = alertRepository;
        this.timelineRepository = timelineRepository;
        this.liveEventService = liveEventService;
    }

    public Alert raise(String incidentId, String rule, String severity, String title, String evidence, String nextAction) {
        Alert a = new Alert();
        a.setId("AL-" + UUID.randomUUID().toString().substring(0, 6));
        a.setIncidentId(incidentId);
        a.setRuleName(rule);
        a.setSeverity(severity);
        a.setTitle(title);
        a.setEvidence(evidence);
        a.setNextAction(nextAction);
        a.setAcknowledged(false);
        a.setResolved(false);
        a.setCreatedAt(Instant.now());
        Alert saved = alertRepository.save(a);
        timelineRepository.save(new TimelineEvent(incidentId, "system", "RescuePulse alert: " + title));
        liveEventService.broadcast("alert", Map.of("id", saved.getId(), "severity", severity, "title", title));
        return saved;
    }

    public Alert acknowledge(String id) {
        Alert a = alertRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Alert not found: " + id));
        a.setAcknowledged(true);
        Alert saved = alertRepository.save(a);
        timelineRepository.save(new TimelineEvent(a.getIncidentId(), "operator", "Alert acknowledged: " + a.getTitle()));
        return saved;
    }

    public Alert resolve(String id) {
        Alert a = alertRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Alert not found: " + id));
        a.setResolved(true);
        Alert saved = alertRepository.save(a);
        timelineRepository.save(new TimelineEvent(a.getIncidentId(), "operator", "Alert resolved: " + a.getTitle()));
        return saved;
    }

    public int acknowledgeAll() {
        List<Alert> open = alertRepository.findByResolvedFalse();
        int count = 0;
        for (Alert a : open) {
            if (!a.isAcknowledged()) {
                a.setAcknowledged(true);
                alertRepository.save(a);
                count++;
            }
        }
        return count;
    }
}
