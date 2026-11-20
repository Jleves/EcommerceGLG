package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.dto.MetricsSummaryResponse;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Hour;
import com.ashenox.starter.metrics.dto.MetricsSummaryResponse.Weekday;
import com.ashenox.starter.metrics.repository.MetricsReportQueries;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.stream.IntStream;

@Service
public class MetricsReportService {
    private final MetricsPeriodResolver periods;
    private final MetricsReportQueries queries;

    public MetricsReportService(MetricsPeriodResolver periods, MetricsReportQueries queries) {
        this.periods = periods;
        this.queries = queries;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public MetricsSummaryResponse summary(String from, String to, Long categoryId, Long subcategoryId) {
        if ((categoryId != null && categoryId <= 0)
                || (subcategoryId != null && (subcategoryId <= 0 || categoryId == null))) {
            throw MetricsException.invalidReport();
        }

        var period = periods.resolve(from, to, queries.captureStartedAt());
        var range = period.effective();
        if (categoryId != null && (range == null || !queries.hasCategoryPath(range, categoryId, subcategoryId))) {
            throw MetricsException.invalidReport();
        }

        var data = range == null ? MetricsReportQueries.Summary.empty() : queries.querySummary(range, categoryId, subcategoryId);
        var hours = IntStream.range(0, 24).mapToObj(hour ->
                new Hour(hour, data.hours().getOrDefault(hour, 0L))).toList();
        var weekdays = IntStream.rangeClosed(1, 7).mapToObj(day ->
                new Weekday(day, data.weekdays().getOrDefault(day, 0L))).toList();
        return new MetricsSummaryResponse(MetricsValues.ZONE.getId(), period.captureStartedAt(), period.retainedFrom(),
                period.requested(), range, data.totals(), hours, weekdays, data.searches(), data.emptySearches(),
                data.products(), data.categories(), data.subcategories());
    }
}
