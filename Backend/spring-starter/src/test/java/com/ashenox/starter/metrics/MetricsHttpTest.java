package com.ashenox.starter.metrics;

import com.ashenox.starter.metrics.dto.SessionResolution;
import com.ashenox.starter.metrics.service.*;
import com.ashenox.starter.shared.error.ApiErrorCode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.http.MediaType;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties="spring.datasource.url=jdbc:h2:mem:metricshttp;DB_CLOSE_DELAY=-1;MODE=MySQL;DATABASE_TO_LOWER=TRUE")
class MetricsHttpTest {
    @Autowired MockMvc mvc;
    @MockitoBean MetricsSessionService sessions;
    @MockitoBean MetricsIngestionService ingestion;
    @MockitoBean com.ashenox.starter.security.jwt.JWTUtil jwt;
    @Test void expiredAuthenticationDoesNotBypassCsrf() throws Exception {
        when(jwt.extractUserId("expired")).thenThrow(mock(io.jsonwebtoken.ExpiredJwtException.class));
        mvc.perform(post("/api/public/metrics/events").cookie(new jakarta.servlet.http.Cookie(com.ashenox.starter.auth.cookie.AuthCookieService.ACCESS_TOKEN,"expired"))
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(ingestion);
    }
    @Test void csrfRequiredEvenForAnonymousMetrics() throws Exception {
        mvc.perform(post("/api/public/metrics/events").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(ingestion);
    }
    @Test void publicAndAuthenticatedEventsReachSameService() throws Exception {
        mvc.perform(post("/api/public/metrics/events").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/public/metrics/events").with(csrf()).with(user("employee").roles("USER")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isNoContent());
        verify(ingestion,times(2)).accept(isNull(),any(),any());
    }
    @Test void domainFailuresUseSharedErrorContract() throws Exception {
        doThrow(new MetricsException(409,ApiErrorCode.METRICS_IDENTITY_CONFLICT)).when(ingestion).accept(any(),any(),any());
        mvc.perform(post("/api/public/metrics/events").with(csrf()).cookie(new jakarta.servlet.http.Cookie("GLG_METRICS","test")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("code").value("METRICS_IDENTITY_CONFLICT")).andExpect(jsonPath("path").value("/api/public/metrics/events"));
    }
    @Test void excessiveBodyAndMalformedTimeAreRejected() throws Exception {
        mvc.perform(post("/api/public/metrics/events").with(csrf()).contentType(MediaType.APPLICATION_JSON).content(" ".repeat(4097)))
                .andExpect(status().isPayloadTooLarge());
        mvc.perform(post("/api/public/metrics/events").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{\"occurredAt\":\"invalid\"}"))
                .andExpect(status().isBadRequest());
    }
    @Test void disabledResolutionDoesNotEmitCookieAndUsesNoStore() throws Exception {
        when(sessions.resolve(any(),any(),any(),any(),any())).thenReturn(new MetricsSessionService.Resolved(SessionResolution.disabled(java.time.Instant.now()),null));
        mvc.perform(post("/api/public/metrics/session").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(jsonPath("status").value("DISABLED"))
                .andExpect(jsonPath("sessionRef").doesNotExist()).andExpect(cookie().doesNotExist("GLG_METRICS"))
                .andExpect(header().string("Cache-Control","no-store"));
    }
    @Test void transientDatabaseFailureIs503() throws Exception {
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("test")).when(ingestion).accept(any(),any(),any());
        mvc.perform(post("/api/public/metrics/events").with(csrf()).cookie(new jakarta.servlet.http.Cookie("GLG_METRICS","test")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isServiceUnavailable()).andExpect(jsonPath("code").value("METRICS_UNAVAILABLE"));
    }
    @Test void onlyResolutionEmitsIndependentHttpOnlyCookie() throws Exception {
        when(sessions.resolve(any(),any(),any(),any(),any())).thenReturn(new MetricsSessionService.Resolved(
                new SessionResolution(java.util.UUID.randomUUID().toString(),"PENDING",java.time.Instant.now(),java.time.Instant.now(),java.time.Instant.now().plusSeconds(1800)),"test-secret"));
        mvc.perform(post("/api/public/metrics/session").with(csrf()).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk()).andExpect(cookie().httpOnly("GLG_METRICS",true))
                .andExpect(cookie().path("GLG_METRICS","/api/public")).andExpect(cookie().maxAge("GLG_METRICS",2400))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("test-secret"))));
    }
}
