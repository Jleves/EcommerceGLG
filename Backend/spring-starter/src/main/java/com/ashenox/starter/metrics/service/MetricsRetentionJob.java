package com.ashenox.starter.metrics.service;

import com.ashenox.starter.metrics.repository.MetricsRetentionRepository;
import com.ashenox.starter.metrics.repository.MetricsRetentionRepository.Aggregate;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.function.IntSupplier;

@Component
public class MetricsRetentionJob {
    private final MetricsRetentionRepository repository;
    private final Clock clock;

    public MetricsRetentionJob(MetricsRetentionRepository repository, @Qualifier("metricsClock") Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Scheduled(fixedDelay = 600_000, initialDelay = 600_000)
    public void purgeTemporary() {
        purgeTemporary(clock.instant());
    }

    public void purgeTemporary(Instant now) {
        drain(() -> repository.purgeQuotaBatch(now));
        drain(() -> repository.purgePendingBatch(now));
        drain(() -> repository.purgeExpiredSessionBatch(now));
        drain(repository::clearPredecessorBatch);
    }

    @Scheduled(cron = "0 15 3 * * *", zone = "America/Buenos_Aires")
    public void purgeAggregates() {
        purgeAggregates(clock.instant());
    }

    public void purgeAggregates(Instant now) {
        var cutoff = MetricsPeriodResolver.retentionCutoff(MetricsPeriodResolver.businessDate(now));
        for (Aggregate aggregate : Aggregate.values()) {
            drain(() -> repository.purgeAggregateBatch(aggregate, cutoff));
        }
        drain(repository::purgeDimensionBatch);
    }

    private void drain(IntSupplier purgeBatch) {
        int deleted;
        do {
            deleted = purgeBatch.getAsInt();
        } while (deleted > 0);
    }
}
