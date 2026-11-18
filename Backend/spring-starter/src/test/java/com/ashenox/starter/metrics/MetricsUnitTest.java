package com.ashenox.starter.metrics;

import com.ashenox.starter.metrics.config.MetricsProperties;
import com.ashenox.starter.metrics.service.*;
import org.junit.jupiter.api.Test;
import java.time.Instant;
import static org.assertj.core.api.Assertions.*;

class MetricsUnitTest {
    private final SearchTermNormalizer normalizer=new SearchTermNormalizer();
    @Test void normalizesAccentsButPreservesEnye() {
        assertThat(normalizer.normalize("  HORMIGÓN\u00a0  blanco ")).contains("hormigon blanco");
        assertThat(normalizer.normalize("AN\u0303O")).contains("año");
        assertThat(normalizer.normalize("ano")).contains("ano");
    }
    @Test void rejectsEmptyAndOversizedTermsWithoutTruncation() {
        assertThat(normalizer.normalize(" \t ")).isEmpty();
        assertThat(normalizer.normalize(null)).isEmpty();
        assertThat(normalizer.normalize("a".repeat(161))).isEmpty();
        assertThat(normalizer.normalize("a".repeat(160))).contains("a".repeat(160));
    }
    @Test void exactTimeBoundariesAndFingerprint() {
        Instant now=Instant.parse("2026-11-18T03:00:00Z");
        assertThat(MetricsValues.time(now.minusSeconds(300),now)).isEqualTo(now.minusSeconds(300));
        assertThatThrownBy(()->MetricsValues.time(now.minusSeconds(300).minusMillis(1),now)).isInstanceOf(MetricsException.class);
        assertThat(MetricsValues.time(now.plusSeconds(30),now)).isEqualTo(now);
        assertThatThrownBy(()->MetricsValues.time(now.plusSeconds(30).plusMillis(1),now)).isInstanceOf(MetricsException.class);
        assertThat(MetricsValues.fingerprint("a:b","c")).isNotEqualTo(MetricsValues.fingerprint("a","b:c"));
    }
    @Test void enabledCaptureRequiresIndependentKey() {
        MetricsProperties p=new MetricsProperties(); assertThat(p.isKeyValid()).isTrue();
        p.setEnabled(true); assertThat(p.isKeyValid()).isFalse();
        p.setBootstrapKey(java.util.Base64.getEncoder().encodeToString(new byte[32])); assertThat(p.isKeyValid()).isTrue();
    }
    @Test void bootstrapQuotaResetsAndDoesNotTrustAnIdentity() {
        var limiter=new MetricsBootstrapLimiter(); Instant now=Instant.parse("2026-11-18T03:00:00Z");
        for(int i=0;i<20;i++) limiter.acquire("connection",now);
        assertThatThrownBy(()->limiter.acquire("connection",now)).isInstanceOf(MetricsException.class);
        limiter.acquire("connection",now.plusSeconds(60));
    }
}
