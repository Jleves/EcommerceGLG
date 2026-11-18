package com.ashenox.starter.security.jwt;

import jakarta.servlet.http.HttpServletRequest;
import java.util.Set;

public final class PublicAnonymousRoutes {
    private PublicAnonymousRoutes() { }
    public static boolean matches(HttpServletRequest request) {
        String path=request.getRequestURI();
        if("GET".equals(request.getMethod())) return Set.of("/api/public/products","/api/public/catalog","/api/public/offers").contains(path)
                || path.matches("/api/public/products/[^/]+(/related)?");
        return "POST".equals(request.getMethod()) && Set.of("/api/public/metrics/session","/api/public/metrics/session/confirm","/api/public/metrics/activity","/api/public/metrics/events").contains(path);
    }
}
