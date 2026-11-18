package com.ashenox.starter.metrics.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.UUID;

public final class MetricsValues {
    public static final ZoneId ZONE = ZoneId.of("America/Buenos_Aires");
    private MetricsValues() { }
    public static String uuid(String value) {
        try {
            if (value == null || value.length() != 36 || !UUID.fromString(value).toString().equalsIgnoreCase(value)) throw MetricsException.invalid();
            return UUID.fromString(value).toString();
        } catch (IllegalArgumentException e) { throw MetricsException.invalid(); }
    }
    public static Instant time(Instant value, Instant now) {
        if (value == null || value.isBefore(now.minusSeconds(300)) || value.isAfter(now.plusSeconds(30))) throw MetricsException.invalid();
        return (value.isAfter(now) ? now : value).truncatedTo(ChronoUnit.MILLIS);
    }
    public static String hash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8))); }
        catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    // Length prefixes avoid ambiguity even when a query contains separator characters.
    public static String fingerprint(Object... values) {
        StringBuilder b = new StringBuilder();
        for (Object v : values) { String s = v == null ? "" : v.toString(); b.append(s.length()).append(':').append(s); }
        return hash(b.toString());
    }
}
