package com.ashenox.starter.metrics.controller;

import com.ashenox.starter.metrics.dto.SessionResolution;
import com.ashenox.starter.metrics.service.MetricsSessionService;
import com.ashenox.starter.shared.config.AppProperties;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.ResponseCookie;
import org.springframework.web.bind.annotation.*;
import java.time.Clock;
import java.time.Instant;

@RestController
@RequestMapping("/api/public/metrics")
public class MetricsSessionController {
    public static final String COOKIE="GLG_METRICS";
    private final MetricsSessionService service;
    private final Clock clock;
    private final AppProperties properties;
    public MetricsSessionController(MetricsSessionService service,@Qualifier("metricsClock") Clock clock,AppProperties properties) { this.service=service; this.clock=clock; this.properties=properties; }
    public record ResolveRequest(String bootstrapId,Instant activityAt) { }
    public record ActivityRequest(String sessionRef,Instant activityAt) { }
    @PostMapping("/session")
    public SessionResolution resolve(@CookieValue(name=COOKIE,required=false) String cookie,@RequestBody ResolveRequest request,HttpServletResponse response,jakarta.servlet.http.HttpServletRequest servletRequest) {
        response.setHeader("Cache-Control","no-store");
        var result=service.resolve(cookie,request.bootstrapId(),request.activityAt(),clock.instant(),servletRequest.getRemoteAddr());
        if(result.cookie()!=null) response.addHeader("Set-Cookie",ResponseCookie.from(COOKIE,result.cookie()).httpOnly(true).sameSite("Lax").path("/api/public")
                .secure(properties.getSecurity().getCookies().isSecure()).maxAge(2400).build().toString());
        return result.body();
    }
    @PostMapping("/session/confirm")
    public SessionResolution confirm(@CookieValue(name=COOKIE,required=false) String cookie,@RequestBody ActivityRequest request,HttpServletResponse response) {
        response.setHeader("Cache-Control","no-store");
        return service.confirm(cookie,request.sessionRef(),request.activityAt(),clock.instant());
    }
    @PostMapping("/activity")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void activity(@CookieValue(name=COOKIE,required=false) String cookie,@RequestBody ActivityRequest request) {
        service.touch(cookie,request.sessionRef(),request.activityAt(),clock.instant());
    }
}
