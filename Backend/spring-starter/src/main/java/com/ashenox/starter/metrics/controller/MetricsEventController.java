package com.ashenox.starter.metrics.controller;

import com.ashenox.starter.metrics.dto.MetricsEventRequest;
import com.ashenox.starter.metrics.service.MetricsIngestionService;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/public/metrics/events")
public class MetricsEventController {
    private final MetricsIngestionService service;
    private final Clock clock;
    public MetricsEventController(MetricsIngestionService service,@Qualifier("metricsClock") Clock clock) { this.service=service; this.clock=clock; }
    @PostMapping
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void ingest(@CookieValue(name=MetricsSessionController.COOKIE,required=false) String cookie,@RequestBody MetricsEventRequest request) {
        service.accept(cookie,request,clock.instant());
    }
}
