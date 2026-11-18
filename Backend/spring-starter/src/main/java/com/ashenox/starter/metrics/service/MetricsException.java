package com.ashenox.starter.metrics.service;

import com.ashenox.starter.shared.error.ApiErrorCode;

public class MetricsException extends RuntimeException {
    public final int status;
    public final ApiErrorCode code;
    public final long retryAfter;
    public MetricsException(int status, ApiErrorCode code) { this(status, code, 0); }
    public MetricsException(int status, ApiErrorCode code, long retryAfter) {
        super("No se pudo aceptar la captura de métricas.");
        this.status = status; this.code = code; this.retryAfter = retryAfter;
    }
    public static MetricsException invalid() { return new MetricsException(400, ApiErrorCode.METRICS_INVALID); }
    public static MetricsException expired() { return new MetricsException(409, ApiErrorCode.METRICS_SESSION_EXPIRED); }
}
