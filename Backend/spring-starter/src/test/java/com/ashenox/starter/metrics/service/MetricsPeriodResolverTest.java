package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Range;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MetricsPeriodResolverTest {
    @Test
    void presetsUseInclusiveBusinessCalendarAndClampMonthEnds() {
        LocalDate today = LocalDate.parse("2024-08-31");
        assertThat(MetricsPeriodResolver.lastDays(today, 7).from()).isEqualTo("2024-08-25");
        assertThat(MetricsPeriodResolver.lastDays(today, 30).from()).isEqualTo("2024-08-02");
        assertThat(MetricsPeriodResolver.lastMonths(today, 6).from()).isEqualTo("2024-03-01");
        assertThat(MetricsPeriodResolver.lastMonths(today.minusYears(1), 6).from()).isEqualTo("2023-03-01");
        assertThat(MetricsPeriodResolver.lastMonths(LocalDate.parse("2026-11-13"), 6).from()).isEqualTo("2026-05-14");
        assertThat(MetricsPeriodResolver.retentionCutoff(LocalDate.parse("2024-02-29"))).isEqualTo("2023-03-01");
        assertThat(MetricsPeriodResolver.retentionCutoff(LocalDate.parse("2025-02-28"))).isEqualTo("2024-02-29");
    }

    @Test
    void todayChangesAtMidnightInBuenosAiresAndRejectsInvalidRanges() {
        var before = resolverAt("2026-11-19T02:59:59.999Z");
        var after = resolverAt("2026-11-19T03:00:00Z");
        assertThat(before.resolve(null, null, null).requested()).isEqualTo(range("2026-10-20", "2026-11-18"));
        assertThat(after.resolve(null, null, null).requested()).isEqualTo(range("2026-10-21", "2026-11-19"));
        assertThatThrownBy(() -> before.resolve("2026-11-18", "2026-11-19", null)).isInstanceOf(MetricsException.class);
        assertThatThrownBy(() -> after.resolve("2026-11-19", "2026-11-18", null)).isInstanceOf(MetricsException.class);
        assertThatThrownBy(() -> after.resolve("2026-11-19", null, null)).isInstanceOf(MetricsException.class);
        assertThatThrownBy(() -> after.resolve("2026-02-29", "2026-11-19", null)).isInstanceOf(MetricsException.class);
    }

    @Test
    void coverageDistinguishesNeverCapturedFromExpiredAndPartialRanges() {
        var resolver = resolverAt("2026-11-19T04:00:00Z");
        Instant first = Instant.parse("2026-11-18T02:00:00Z");
        var never = resolver.resolve(null, null, null);
        assertThat(never.retainedFrom()).isNull();
        assertThat(never.effective()).isNull();
        assertThat(resolver.resolve("2026-11-01", "2026-11-16", first).effective()).isNull();
        var partial = resolver.resolve("2026-11-01", "2026-11-18", first);
        assertThat(partial.captureStartedAt()).isEqualTo(first);
        assertThat(partial.retainedFrom()).isEqualTo("2026-11-17");
        assertThat(partial.effective()).isEqualTo(range("2026-11-17", "2026-11-18"));
        assertThat(resolver.resolve("2026-11-18", "2026-11-19", first).effective())
                .isEqualTo(range("2026-11-18", "2026-11-19"));
        assertThat(resolver.resolve("2025-01-01", "2025-12-15", Instant.parse("2020-01-01T04:00:00Z")).effective())
                .isEqualTo(range("2025-11-20", "2025-12-15"));
    }

    private MetricsPeriodResolver resolverAt(String value) {
        return new MetricsPeriodResolver(Clock.fixed(Instant.parse(value), ZoneOffset.UTC));
    }

    private Range range(String first, String last) {
        return new Range(LocalDate.parse(first), LocalDate.parse(last));
    }
}
