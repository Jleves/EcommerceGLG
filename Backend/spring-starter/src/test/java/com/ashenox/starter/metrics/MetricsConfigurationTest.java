package com.ashenox.starter.metrics;

import com.ashenox.starter.metrics.config.MetricsProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.validation.autoconfigure.ValidationAutoConfiguration;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MetricsConfigurationTest {
    private static final String KEY = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=";
    private static final String LEGACY_KEY = "AQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQEBAQE=";

    @Test
    void productionDefaultsLeaveCaptureOffWithoutAKey() {
        environment(Map.of()).run(context -> {
            assertThat(context).hasNotFailed();
            var properties = context.getBean(MetricsProperties.class);
            assertThat(properties.isEnabled()).isFalse();
            assertThat(properties.getBootstrapKey()).isEmpty();
        });
    }

    @Test
    void canonicalKeyTakesPrecedenceAndLegacyKeyRemainsUsable() {
        environment(Map.of("METRICS_ENABLED", "true", "METRICS_BOOTSTRAP_KEY", KEY, "METRIC_KEY", LEGACY_KEY))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var properties = context.getBean(MetricsProperties.class);
                    assertThat(properties.isEnabled()).isTrue();
                    assertThat(properties.getBootstrapKey()).isEqualTo(KEY);
                });
        environment(Map.of("METRICS_ENABLED", "true", "METRIC_KEY", LEGACY_KEY))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    var properties = context.getBean(MetricsProperties.class);
                    assertThat(properties.isEnabled()).isTrue();
                    assertThat(properties.getBootstrapKey()).isEqualTo(LEGACY_KEY);
                });
    }

    @Test
    void enablingCaptureRequiresAValidKey() {
        var invalidEnvironments = List.<Map<String, Object>>of(Map.of("METRICS_ENABLED", "true"),
                Map.of("METRICS_ENABLED", "true", "METRICS_BOOTSTRAP_KEY", "invalid", "METRIC_KEY", LEGACY_KEY));
        for (var vars : invalidEnvironments) {
            environment(vars).run(context -> {
                assertThat(context).hasFailed();
                assertThat(context.getStartupFailure()).hasStackTraceContaining("clave Base64 de 256 bits");
            });
        }
    }

    private static ApplicationContextRunner environment(Map<String, Object> variables) {
        return new ApplicationContextRunner()
                .withInitializer(context -> {
                    var sources = context.getEnvironment().getPropertySources();
                    sources.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
                    sources.replace(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
                            new SystemEnvironmentPropertySource(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, variables));
                    new ConfigDataApplicationContextInitializer().initialize(context);
                })
                .withConfiguration(AutoConfigurations.of(ValidationAutoConfiguration.class))
                .withUserConfiguration(TestConfiguration.class);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MetricsProperties.class)
    static class TestConfiguration {
    }
}
