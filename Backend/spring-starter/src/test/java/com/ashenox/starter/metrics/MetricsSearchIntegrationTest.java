package com.ashenox.starter.metrics;

import com.ashenox.starter.catalog.product.controller.PublicProductController;
import com.ashenox.starter.catalog.product.dto.PublicProductPageResponse;
import com.ashenox.starter.catalog.product.service.PublicProductService;
import com.ashenox.starter.metrics.config.MetricsProperties;
import com.ashenox.starter.metrics.repository.MetricsRepository;
import com.ashenox.starter.metrics.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import java.time.*;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

class MetricsSearchIntegrationTest {
    final PublicProductService catalog=mock(PublicProductService.class);
    final MetricsSearchService metrics=mock(MetricsSearchService.class);
    final Instant now=Instant.parse("2026-11-18T12:00:00Z");
    final PublicProductController controller=new PublicProductController(catalog,metrics,Clock.fixed(now,ZoneOffset.UTC));
    MockHttpServletRequest request(boolean identified) {
        var request=new MockHttpServletRequest("GET","/api/public/products"); request.setParameter("q","cemento");
        if(identified) {
            request.addHeader("X-Metrics-Search-Id",UUID.randomUUID().toString());
            request.addHeader("X-Metrics-Occurred-At",now.toString());
            request.addHeader("X-Metrics-Session",UUID.randomUUID().toString());
            request.setCookies(new jakarta.servlet.http.Cookie("GLG_METRICS","secret"));
        }
        return request;
    }
    @Test void resolvedQueryDelegatesRealTotalAfterReadAndDoesNotQueryAgain() {
        var result=new PublicProductPageResponse(List.of(),4,20,15,1);
        when(catalog.list(4,20,"cemento",null,null,null,List.of())).thenReturn(result);
        var response=new MockHttpServletResponse(); var request=request(true);
        assertThat(controller.list(4,20,"cemento",null,null,null,List.of(),request,response)).isSameAs(result);
        var order=inOrder(catalog,metrics);
        order.verify(catalog).list(4,20,"cemento",null,null,null,List.of());
        order.verify(metrics).recordSearch(any(),eq("cemento"),eq(15L),eq(now));
        verifyNoMoreInteractions(catalog);
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        // Delivery happens after this return: dropping it cannot undo the completed capture.
    }
    @Test void ordinaryGetsAndFailedQueriesDoNotCapture() {
        when(catalog.list(0,20,"cemento",null,null,null,List.of())).thenReturn(new PublicProductPageResponse(List.of(),0,20,0,0));
        controller.list(0,20,"cemento",null,null,null,List.of(),request(false),new MockHttpServletResponse());
        verifyNoInteractions(metrics);
        when(catalog.list(0,20,"cemento",null,null,null,List.of())).thenThrow(new IllegalStateException("catalog failed"));
        assertThatThrownBy(()->controller.list(0,20,"cemento",null,null,null,List.of(),request(true),new MockHttpServletResponse())).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(metrics);
    }
    @Test void failedMetricsTransactionDoesNotLoseCatalogResponse() {
        var repository=mock(MetricsRepository.class); var properties=new MetricsProperties(); properties.setEnabled(true);
        var realMetrics=new MetricsSearchService(repository,properties,new SearchTermNormalizer());
        when(repository.write(any())).thenThrow(new org.springframework.dao.DataAccessResourceFailureException("unavailable"));
        var realController=new PublicProductController(catalog,realMetrics,Clock.fixed(now,ZoneOffset.UTC));
        var result=new PublicProductPageResponse(List.of(),0,20,0,0);
        when(catalog.list(0,20,"cemento",null,null,null,List.of())).thenReturn(result);
        assertThat(realController.list(0,20,"cemento",null,null,null,List.of(),request(true),new MockHttpServletResponse())).isSameAs(result);
        verify(repository).write(any());
    }
}
