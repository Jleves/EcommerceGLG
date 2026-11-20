package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Range;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;

@Component
public class MetricsPeriodResolver {
    private final Clock clock;

    public MetricsPeriodResolver(@Qualifier("metricsClock") Clock clock) {
        this.clock = clock;
    }

    record Period(Instant captureStartedAt, LocalDate retainedFrom, Range requested, Range effective) {}

    Period resolve(String from, String to, Instant captureStartedAt) {
        LocalDate today = businessDate(clock.instant());
        Range requested = requestedRange(from, to, today);
        if (captureStartedAt == null) {
            return new Period(null, null, requested, null);
        }

        LocalDate cutoff = retentionCutoff(today);
        LocalDate firstCaptureDate = businessDate(captureStartedAt);
        LocalDate retainedFrom = firstCaptureDate.isAfter(cutoff) ? firstCaptureDate : cutoff;
        LocalDate effectiveFrom = requested.from().isAfter(retainedFrom) ? requested.from() : retainedFrom;
        Range effective = effectiveFrom.isAfter(requested.to()) ? null : new Range(effectiveFrom, requested.to());
        return new Period(captureStartedAt, retainedFrom, requested, effective);
    }

    private Range requestedRange(String from, String to, LocalDate today) {
        if (from == null && to == null) {
            return lastDays(today, 30);
        }
        if (from == null || to == null) {
            throw MetricsException.invalidReport();
        }
        try {
            LocalDate start = LocalDate.parse(from);
            LocalDate end = LocalDate.parse(to);
            if (start.isAfter(end) || end.isAfter(today)) {
                throw MetricsException.invalidReport();
            }
            return new Range(start, end);
        } catch (DateTimeParseException ex) {
            throw MetricsException.invalidReport();
        }
    }

    static Range lastDays(LocalDate today, int days) {
        return new Range(today.minusDays(days - 1L), today);
    }

    static Range lastMonths(LocalDate today, int months) {
        return new Range(today.minusMonths(months).plusDays(1), today);
    }

    static LocalDate retentionCutoff(LocalDate today) {
        return lastMonths(today, 12).from();
    }

    static LocalDate businessDate(Instant instant) {
        return instant.atZone(MetricsValues.ZONE).toLocalDate();
    }
}
