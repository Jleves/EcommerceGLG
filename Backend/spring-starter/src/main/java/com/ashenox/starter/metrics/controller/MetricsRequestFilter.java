package com.ashenox.starter.metrics.controller;

import com.ashenox.starter.shared.error.ApiErrorCode;
import com.ashenox.starter.shared.error.ApiErrorResponder;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import java.io.*;

/** Bounded read also handles chunked requests (Content-Length is not trusted). */
@Component
public class MetricsRequestFilter extends OncePerRequestFilter {
    private final ApiErrorResponder errors;
    public MetricsRequestFilter(ApiErrorResponder errors) { this.errors=errors; }
    @Override protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !java.util.Set.of("/api/public/metrics/session","/api/public/metrics/session/confirm","/api/public/metrics/activity","/api/public/metrics/events").contains(request.getRequestURI());
    }
    @Override protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain) throws ServletException,IOException {
        byte[] body=request.getInputStream().readNBytes(4097);
        if(body.length>4096) { errors.write(request,response,413,ApiErrorCode.METRICS_BODY_TOO_LARGE,"Cuerpo de métricas demasiado grande."); return; }
        // Bootstrap limiting is finalized in the service after validating whether the cookie identifies an active session.
        chain.doFilter(new HttpServletRequestWrapper(request) {
            @Override public ServletInputStream getInputStream() {
                var input=new ByteArrayInputStream(body);
                return new ServletInputStream() {
                    public int read() { return input.read(); }
                    public boolean isFinished() { return input.available()==0; }
                    public boolean isReady() { return true; }
                    public void setReadListener(ReadListener listener) { throw new UnsupportedOperationException(); }
                };
            }
            @Override public BufferedReader getReader() { return new BufferedReader(new InputStreamReader(getInputStream(),java.nio.charset.StandardCharsets.UTF_8)); }
        },response);
    }
}
