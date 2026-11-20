package com.ashenox.starter.metrics.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record MetricsSummaryResponse(
        String zone, Instant captureStartedAt, LocalDate retainedFrom, Range requestedRange, Range effectiveRange,
        Totals totals, List<Hour> hours, List<Weekday> weekdays, List<Term> searches, List<Term> emptySearches,
        List<Entity> products, List<Entity> categories, List<Subcategory> subcategories) {

    public record Range(LocalDate from, LocalDate to) {}
    public record Totals(long sessions, long searches, long emptySearches) {}
    public record Hour(int hour, long count) {}
    public record Weekday(int isoDay, long count) {}
    public record Term(String term, long count) {}
    public record Entity(long id, String name, boolean deleted, long count) {}
    public record Subcategory(long id, long parentId, int level, String name, boolean deleted, long count) {}
}
