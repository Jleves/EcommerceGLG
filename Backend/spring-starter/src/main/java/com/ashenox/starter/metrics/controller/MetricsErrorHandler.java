package com.ashenox.starter.metrics.controller;

import com.ashenox.starter.metrics.service.MetricsException;
import com.ashenox.starter.shared.error.ApiError;
import com.ashenox.starter.shared.error.ApiErrorCode;
import com.ashenox.starter.shared.error.ApiErrorResponder;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.Order;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@Order(-10)
@RestControllerAdvice(assignableTypes={MetricsSessionController.class,MetricsEventController.class,MetricsReportController.class})
public class MetricsErrorHandler {
    private final ApiErrorResponder errors;
    public MetricsErrorHandler(ApiErrorResponder errors) { this.errors=errors; }
    @ExceptionHandler(MetricsException.class)
    public ResponseEntity<ApiError> domain(MetricsException e,HttpServletRequest request) {
        var builder=ResponseEntity.status(e.status);
        if(e.retryAfter>0) builder.header("Retry-After",Long.toString(e.retryAfter));
        return builder.body(errors.create(request,e.status,e.code,e.getMessage()));
    }
    @ExceptionHandler({org.springframework.dao.DataAccessException.class,org.springframework.transaction.TransactionException.class})
    public ResponseEntity<ApiError> unavailable(RuntimeException e,HttpServletRequest request) {
        String message = "GET".equals(request.getMethod())
                ? "Reporte temporalmente no disponible." : "Captura temporalmente no disponible.";
        return ResponseEntity.status(503).body(errors.create(request,503,ApiErrorCode.METRICS_UNAVAILABLE,message));
    }
}
