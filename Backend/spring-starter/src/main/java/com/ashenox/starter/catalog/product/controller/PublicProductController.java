package com.ashenox.starter.catalog.product.controller;

import com.ashenox.starter.catalog.product.dto.PublicProductDetailResponse;
import com.ashenox.starter.catalog.product.dto.PublicProductPageResponse;
import com.ashenox.starter.catalog.product.service.PublicProductService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import com.ashenox.starter.metrics.service.MetricsSearchService;
import com.ashenox.starter.metrics.service.MetricsValues;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

@RestController
@RequestMapping("/api/public/products")
public class PublicProductController {
    private final PublicProductService service;
    private final MetricsSearchService metrics;
    private final java.time.Clock metricsClock;
    public PublicProductController(PublicProductService service, MetricsSearchService metrics,
            @org.springframework.beans.factory.annotation.Qualifier("metricsClock") java.time.Clock metricsClock) {
        this.service = service;
        this.metrics = metrics;
        this.metricsClock = metricsClock;
    }

    @GetMapping
    public PublicProductPageResponse list(@RequestParam(defaultValue = "0") int page,
                                          @RequestParam(defaultValue = "20") int size,
                                          @RequestParam(required = false) String q,
                                          @RequestParam(required = false) Long categoriaId,
                                          @RequestParam(required = false) Long subcategoriaId,
                                          @RequestParam(required = false) String marca,
                                          @RequestParam(name = "atributo", required = false) List<String> atributos,
                                          HttpServletRequest request, HttpServletResponse response) {
        var result = service.list(page, size, q, categoriaId, subcategoriaId, marca,
                atributos == null ? List.of() : atributos);
        String searchId = request.getHeader("X-Metrics-Search-Id");
        if (searchId != null) {
            response.setHeader("Cache-Control", "no-store");
            String cookie = null;
            if (request.getCookies() != null) for (var c : request.getCookies()) if (c.getName().equals("GLG_METRICS")) cookie = c.getValue();
            java.util.ArrayList<Object> parameters = new java.util.ArrayList<>();
            request.getParameterMap().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).forEach(entry -> {
                parameters.add(entry.getKey()); parameters.add(entry.getValue().length);
                java.util.Collections.addAll(parameters, entry.getValue());
            });
            metrics.recordSearch(new MetricsSearchService.SearchActionContext(searchId,
                    request.getHeader("X-Metrics-Occurred-At"), request.getHeader("X-Metrics-Session"), cookie,
                    MetricsValues.fingerprint(parameters.toArray())), q, result.totalElements(), metricsClock.instant());
        }
        return result;
    }

    @GetMapping("/{id}")
    public PublicProductDetailResponse getById(@PathVariable Long id) {
        return service.getById(id);
    }

    @GetMapping("/{id}/related")
    public PublicProductPageResponse related(@PathVariable Long id) {
        return service.related(id);
    }
}
