package com.ashenox.starter.metrics.config;

import java.time.Clock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class MetricsClockConfiguration {
    @Bean("metricsClock") public Clock metricsClock() { return Clock.systemUTC(); }
}
