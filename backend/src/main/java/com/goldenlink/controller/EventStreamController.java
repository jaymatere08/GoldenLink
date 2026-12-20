package com.goldenlink.controller;

import com.goldenlink.service.LiveEventService;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/events")
public class EventStreamController {
    private final LiveEventService liveEventService;

    public EventStreamController(LiveEventService liveEventService) {
        this.liveEventService = liveEventService;
    }

    @GetMapping(produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() {
        return liveEventService.subscribe();
    }
}
