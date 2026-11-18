package com.ashenox.starter.metrics.dto;

import java.time.Instant;

@com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
public record SessionResolution(String sessionRef, String status, Instant serverNow,
                                Instant lastActivityAt, Instant expiresAt) {
    public static SessionResolution disabled(Instant now) { return new SessionResolution(null,"DISABLED",now,null,null); }
}
