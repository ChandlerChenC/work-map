package com.workmap.controller;

import com.workmap.security.CurrentUser;
import com.workmap.security.SessionUser;
import com.workmap.service.EventHub;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
public class EventsController {

    private final EventHub eventHub;

    public EventsController(EventHub eventHub) {
        this.eventHub = eventHub;
    }

    @GetMapping(value = "/api/events", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter events(@CurrentUser SessionUser user) {
        return eventHub.subscribe(user.id());
    }
}