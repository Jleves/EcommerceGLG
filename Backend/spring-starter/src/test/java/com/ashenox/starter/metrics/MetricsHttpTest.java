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
    private static final String SUMMARY = "/api/admin/metrics/summary";
    @Autowired MockMvc mvc;
    @MockitoBean MetricsSessionService sessions;
    @MockitoBean MetricsIngestionService ingestion;
    @MockitoBean com.ashenox.starter.security.jwt.JWTUtil jwt;
    @Test void reportRejectsAnonymousUsersAndInvalidCredentials() throws Exception {
        when(jwt.extractUserId("expired")).thenThrow(mock(io.jsonwebtoken.ExpiredJwtException.class));
        when(jwt.extractUserId("invalid")).thenThrow(new io.jsonwebtoken.JwtException("test"));
        mvc.perform(get(SUMMARY)).andExpect(status().isUnauthorized());
        mvc.perform(get(SUMMARY).with(user("employee").roles("USER")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.searches").doesNotExist());
        for (String token : java.util.List.of("expired", "invalid")) {
            mvc.perform(get(SUMMARY).cookie(new jakarta.servlet.http.Cookie(
                            com.ashenox.starter.auth.cookie.AuthCookieService.ACCESS_TOKEN, token)))
                    .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.totals").doesNotExist());
        }
    }

    @Test void administratorsReceiveAnUncacheableSummaryWithExplicitEmptyCoverage() throws Exception {
        for (String role : java.util.List.of("ADMIN", "SUPER_ADMIN")) {
            mvc.perform(get(SUMMARY).with(user("admin").roles(role)))
                    .andExpect(status().isOk())
                    .andExpect(header().string("Cache-Control", "no-store"))
                    .andExpect(jsonPath("$.zone").value("America/Buenos_Aires"))
                    .andExpect(jsonPath("$.captureStartedAt").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.retainedFrom").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.effectiveRange").value(org.hamcrest.Matchers.nullValue()))
                    .andExpect(jsonPath("$.totals.sessions").value(0))
                    .andExpect(jsonPath("$.hours.length()").value(24))
                    .andExpect(jsonPath("$.weekdays.length()").value(7))
                    .andExpect(jsonPath("$.sessionRef").doesNotExist());
        }
    }

    @Test void reportRejectsInvalidPeriodsAndHierarchy() throws Exception {
        mvc.perform(get(SUMMARY).with(user("admin").roles("ADMIN")).param("from", "2024-01-13"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("METRICS_INVALID"));
        mvc.perform(get(SUMMARY).with(user("admin").roles("ADMIN")).param("from", "2024-02-30").param("to", "2024-03-01"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("METRICS_INVALID"));
        mvc.perform(get(SUMMARY).with(user("admin").roles("ADMIN")).param("subcategoryId", "42"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("METRICS_INVALID"));
        mvc.perform(get(SUMMARY).with(user("admin").roles("ADMIN")).param("categoryId", "42"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("METRICS_INVALID"));
        mvc.perform(get(SUMMARY).with(user("admin").roles("ADMIN")).param("categoryId", ""))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("METRICS_INVALID"));
    }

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
