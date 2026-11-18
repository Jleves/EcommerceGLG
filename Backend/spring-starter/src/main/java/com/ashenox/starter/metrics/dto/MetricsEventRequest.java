package com.ashenox.starter.metrics.dto;

import java.time.Instant;

public record MetricsEventRequest(String eventId, String sessionRef, Instant occurredAt, String type,
                                  Long productId, Long categoryId, Long subcategoryId) { }
