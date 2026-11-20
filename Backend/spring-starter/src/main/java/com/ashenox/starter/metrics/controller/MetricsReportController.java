package com.ashenox.starter.metrics.controller;

import com.ashenox.starter.metrics.dto.MetricsSummaryResponse;
import com.ashenox.starter.metrics.service.MetricsException;
import com.ashenox.starter.metrics.service.MetricsReportService;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class MetricsReportController {
    private final MetricsReportService reports;

    public MetricsReportController(MetricsReportService reports) {
        this.reports = reports;
    }

    @GetMapping("/api/admin/metrics/summary")
    public ResponseEntity<MetricsSummaryResponse> summary(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String categoryId,
            @RequestParam(required = false) String subcategoryId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(reports.summary(from, to, parseId(categoryId), parseId(subcategoryId)));
    }

    private Long parseId(String value) {
        if (value == null) {
            return null;
        }
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw MetricsException.invalidReport();
        }
    }
}
