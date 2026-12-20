package com.goldenlink.controller;

import com.goldenlink.model.TimelineEvent;
import com.goldenlink.repository.TimelineEventRepository;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;

@RestController
@RequestMapping("/api/timeline")
public class TimelineController {
    private final TimelineEventRepository timelineRepository;

    public TimelineController(TimelineEventRepository timelineRepository) {
        this.timelineRepository = timelineRepository;
    }

    @GetMapping
    public List<TimelineEvent> listEvents(@RequestParam(required = false) String incidentId) {
        if (incidentId != null && !incidentId.isBlank()) {
            return timelineRepository.findByIncidentIdOrderByCreatedAtDesc(incidentId);
        }
        return timelineRepository.findAllByOrderByCreatedAtDesc();
    }

    @GetMapping(value = "/export.csv", produces = "text/csv")
    public ResponseEntity<String> exportCsv() {
        StringBuilder sb = new StringBuilder("time,actor,incident,message\n");
        for (TimelineEvent e : timelineRepository.findAllByOrderByCreatedAtDesc()) {
            sb.append(e.getCreatedAt()).append(",")
                    .append(e.getActor()).append(",")
                    .append(e.getIncidentId() == null ? "" : e.getIncidentId()).append(",\"")
                    .append(String.valueOf(e.getMessage()).replace("\"", "\"\"")).append("\"\n");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=goldenlink-timeline.csv")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(sb.toString());
    }
}
