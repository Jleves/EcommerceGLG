package com.ashenox.starter.catalog.combo.image.storage;

import com.ashenox.starter.catalog.combo.image.model.ComboImage;
import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageRepository;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
import com.ashenox.starter.shared.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.*;

@Component
@RequiredArgsConstructor
public class ComboImageCleanupJob {
    private static final Logger LOGGER = LoggerFactory.getLogger(ComboImageCleanupJob.class);
    private static final List<ComboImageStorageOperation.Status> INITIAL_CLEANUP =
            List.of(PENDING_UPLOAD, UPLOADED, CLEANUP_REQUIRED);

    private final ComboImageStorageOperationRepository operations;
    private final ComboImageRepository images;
    private final ComboRepository combos;
    private final S3ImageStorage storage;
    private final AppProperties properties;
    private final TransactionTemplate transactions;

    @Scheduled(fixedDelayString = "${app.images.cleanup-interval-ms:300000}",
            initialDelayString = "${app.images.cleanup-interval-ms:300000}")
    public void run() {
        var page = PageRequest.of(0, properties.getImages().getCleanupBatchSize());
        var initial = operations.findByStatusInAndNextExecutionAtLessThanEqualOrderByNextExecutionAtAscIdAsc(
                INITIAL_CLEANUP, LocalDateTime.now(), page);
        for (var candidate : initial) {
            process(candidate);
        }
        var recurring = operations.findByStatusInAndNextExecutionAtLessThanEqualOrderByNextExecutionAtAscIdAsc(
                List.of(RECHECK_UPLOAD), LocalDateTime.now(), page);
        for (var candidate : recurring) {
            process(candidate);
        }
    }

    private void process(ComboImageStorageOperation candidate) {
        try {
            if (candidate.getStatus() != RECHECK_UPLOAD
                    && !Boolean.TRUE.equals(transactions.execute(status -> prepare(candidate)))) {
                return;
            }
            transactions.executeWithoutResult(status -> removeObjects(candidate.getId()));
        } catch (RuntimeException failure) {
            LOGGER.error("combo_image_cleanup_transaction_failed operationId={}", candidate.getId(), failure);
        }
    }

    private boolean prepare(ComboImageStorageOperation candidate) {
        // Gallery mutations always lock the combo first. Its operation survives removal of the combo.
        combos.lockById(candidate.getComboId());
        var operation = operations.lockById(candidate.getId()).orElse(null);
        LocalDateTime now = LocalDateTime.now();
        if (operation == null || !INITIAL_CLEANUP.contains(operation.getStatus()) || !operation.isDue(now)) {
            return false;
        }
        var image = images.findByIdAndComboId(operation.getImageId(), operation.getComboId()).orElse(null);
        if (!operation.hasExpectedKeys() || (image != null && (image.getStatus() != ComboImage.Status.PENDING
                || !operation.getRevision().equals(image.getRevision())))) {
            recordFailure(operation, new IllegalStateException("La operación no identifica una foto eliminable."), now);
            return false;
        }
        if (image != null) {
            images.delete(image);
        }
        operation.requireCleanup(now);
        return true;
    }

    private void removeObjects(Long operationId) {
        var operation = operations.lockById(operationId).orElse(null);
        if (operation == null || (operation.getStatus() != CLEANUP_REQUIRED && operation.getStatus() != RECHECK_UPLOAD)
                || !operation.isDue(LocalDateTime.now())) {
            return;
        }
        if (!operation.hasExpectedKeys()) {
            recordFailure(operation, new IllegalStateException("Las claves no pertenecen a la foto del combo."),
                    LocalDateTime.now());
            return;
        }

        RuntimeException failure = deleteKey(operation.getThumbnailKey(), null);
        failure = deleteKey(operation.getDetailKey(), failure);
        LocalDateTime finishedAt = LocalDateTime.now();
        if (failure != null) {
            recordFailure(operation, failure, finishedAt);
            return;
        }
        operation.cleanupSucceeded(finishedAt);
    }

    private RuntimeException deleteKey(String key, RuntimeException previous) {
        try {
            storage.delete(key);
            return previous;
        } catch (RuntimeException failure) {
            if (previous == null) {
                return failure;
            }
            if (previous != failure) {
                previous.addSuppressed(failure);
            }
            return previous;
        }
    }

    private void recordFailure(ComboImageStorageOperation operation, RuntimeException failure, LocalDateTime now) {
        Duration base = properties.getImages().getCleanupRetryBase();
        Duration maximum = properties.getImages().getCleanupRetryMax();
        Duration delay = base.multipliedBy(1L << Math.min(operation.getAttempts(), 20));
        operation.retryAt(now.plus(delay.compareTo(maximum) > 0 ? maximum : delay));
        LOGGER.warn("combo_image_cleanup_retry operationId={} attempts={} nextExecutionAt={}",
                operation.getId(), operation.getAttempts(), operation.getNextExecutionAt(), failure);
    }
}
