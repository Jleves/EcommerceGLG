package com.ashenox.starter.catalog.combo.image;

import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.image.dto.ComboImageResponse;
import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageRepository;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.image.service.ComboImageConflictException;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import com.ashenox.starter.catalog.combo.image.storage.ComboImageCleanupJob;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.catalog.combo.service.ComboService;
import com.ashenox.starter.catalog.product.image.service.ImageStorageUnavailableException;
import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
import com.ashenox.starter.shared.config.AppProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.*;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@TestPropertySource(properties = "app.images.cleanup-interval-ms=3600000")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ComboImageMySqlTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class MySqlTestConfiguration {
        @Bean
        @ServiceConnection
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.4");
        }
    }

    @Autowired private ComboService combos;
    @Autowired private ComboImageService gallery;
    @Autowired private ComboImageCleanupJob cleanup;
    @Autowired private ComboImageRepository images;
    @Autowired private ComboImageStorageOperationRepository operations;
    @Autowired private ComboRepository comboRepository;
    @Autowired private AppProperties properties;
    @Autowired private TransactionTemplate transactions;
    @Autowired private JdbcTemplate jdbc;
    @MockitoBean private S3ImageStorage storage;

    private final Map<String, byte[]> objects = new ConcurrentHashMap<>();
    private Long comboId;
    private MockMultipartFile png;

    @BeforeEach
    void prepareGallery() throws Exception {
        operations.deleteAllInBatch();
        images.deleteAllInBatch();
        comboId = createCombo();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", bytes);
        png = new MockMultipartFile("file", "combo.png", "image/png", bytes.toByteArray());

        when(storage.putAndReportUncertainty(anyString(), any(byte[].class))).thenAnswer(invocation -> {
            objects.put(invocation.getArgument(0), invocation.getArgument(1));
            return false;
        });
        doAnswer(invocation -> {
            objects.remove(invocation.getArgument(0));
            return null;
        }).when(storage).delete(anyString());
    }

    @Test
    void pendingFifthUploadOwnsTheLastSlotAndIsNotVisible() throws Exception {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '18' AND success = TRUE
                """, Integer.class)).isEqualTo(1);
        for (int index = 0; index < 4; index++) {
            gallery.upload(comboId, png);
        }
        var writing = new CountDownLatch(1);
        var finishWrite = new CountDownLatch(1);
        doAnswer(invocation -> {
            objects.put(invocation.getArgument(0), invocation.getArgument(1));
            writing.countDown();
            assertThat(finishWrite.await(20, TimeUnit.SECONDS)).isTrue();
            return false;
        }).when(storage).putAndReportUncertainty(endsWith("/thumb.webp"), any(byte[].class));

        try (var pool = Executors.newFixedThreadPool(2)) {
            var fifth = pool.submit(() -> gallery.upload(comboId, png));
            try {
                assertThat(writing.await(20, TimeUnit.SECONDS)).isTrue();
                assertThat(images.countByComboId(comboId)).isEqualTo(5);
                assertThat(gallery.list(comboId)).hasSize(4);
                var sixth = pool.submit(() -> gallery.upload(comboId, png));
                assertThatThrownBy(() -> sixth.get(20, TimeUnit.SECONDS))
                        .isInstanceOf(ExecutionException.class).hasCauseInstanceOf(ComboImageConflictException.class);
            } finally {
                finishWrite.countDown();
            }
            assertThat(fifth.get(20, TimeUnit.SECONDS).position()).isEqualTo(5);
        }
        assertThat(gallery.list(comboId)).hasSize(5);
        assertThat(gallery.list(comboId).stream().filter(ComboImageResponse::primary)).hasSize(1);
    }

    @Test
    void simultaneousPrimaryChangesKeepOnePrimaryAndMySqlRejectsASecond() throws Exception {
        gallery.upload(comboId, png);
        var second = gallery.upload(comboId, png);
        var third = gallery.upload(comboId, png);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var a = pool.submit(() -> selectAfter(start, second.id()));
            var b = pool.submit(() -> selectAfter(start, third.id()));
            start.countDown();
            assertThat(a.get(20, TimeUnit.SECONDS).primary()).isTrue();
            assertThat(b.get(20, TimeUnit.SECONDS).primary()).isTrue();
        }
        assertThat(gallery.list(comboId).stream().filter(ComboImageResponse::primary)).hasSize(1);
        Long anotherImage = gallery.list(comboId).stream().filter(image -> !image.primary()).findFirst().orElseThrow().id();
        assertThatThrownBy(() -> jdbc.update("UPDATE combo_images SET is_primary = TRUE WHERE id = ?", anotherImage))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void secondWriteFailureFreesTheSlotAndRetriesBothDeletesWithoutTouchingOtherObjects() {
        Long anotherComboId = createCombo();
        var otherImage = gallery.upload(anotherComboId, png);
        String productKey = "products/" + comboId + "/images/1/original/thumb.webp";
        objects.put(productKey, new byte[]{1});
        doThrow(new IllegalStateException("second PUT failed"))
                .when(storage).putAndReportUncertainty(endsWith("/detail.webp"), any(byte[].class));

        assertThatThrownBy(() -> gallery.upload(comboId, png)).isInstanceOf(ImageStorageUnavailableException.class);
        assertThat(images.countByComboId(comboId)).isZero();
        assertThat(gallery.list(comboId)).isEmpty();
        var pending = onlyOperation(comboId);
        assertThat(pending.getStatus()).isEqualTo(CLEANUP_REQUIRED);
        assertThat(objects).containsKey(pending.getThumbnailKey());
        assertThat(pending.getThumbnailKey())
                .isEqualTo("combos/%d/images/%d/%s/thumb.webp".formatted(
                        comboId, pending.getImageId(), pending.getRevision()));
        doThrow(new IllegalStateException("detail DELETE failed")).doAnswer(invocation -> {
            objects.remove(invocation.getArgument(0));
            return null;
        }).when(storage).delete(pending.getDetailKey());

        cleanup.run();
        var afterFailure = operations.findById(pending.getId()).orElseThrow();
        assertThat(afterFailure.getStatus()).isEqualTo(CLEANUP_REQUIRED);
        assertThat(afterFailure.getAttempts()).isEqualTo(1);
        assertThat(afterFailure.getNextExecutionAt()).isAfter(LocalDateTime.now());
        assertThat(objects).doesNotContainKey(pending.getThumbnailKey());
        cleanup.run();
        verify(storage).delete(pending.getDetailKey());
        makeDue(pending);
        cleanup.run();
        verify(storage, times(2)).delete(pending.getThumbnailKey());
        verify(storage, times(2)).delete(pending.getDetailKey());
        assertThat(onlyOperation(comboId).getStatus()).isEqualTo(RECHECK_UPLOAD);
        assertThat(objects).containsOnlyKeys(productKey, key(otherImage.thumbnailUrl()), key(otherImage.detailUrl()));
        verify(storage, never()).delete(productKey);
        verify(storage, never()).delete(key(otherImage.thumbnailUrl()));
        verify(storage, never()).delete(key(otherImage.detailUrl()));
    }

    @Test
    void restartRecoversAnAbandonedUploadAndReapsAnObjectThatArrivesAfterCleanup() {
        doAnswer(invocation -> {
            objects.put(invocation.getArgument(0), invocation.getArgument(1));
            throw new AssertionError("simulated interruption during PUT");
        }).when(storage).putAndReportUncertainty(endsWith("/thumb.webp"), any(byte[].class));
        assertThatThrownBy(() -> gallery.upload(comboId, png)).isInstanceOf(AssertionError.class)
                .hasMessage("simulated interruption during PUT");

        var abandoned = onlyOperation(comboId);
        assertThat(abandoned.getStatus()).isEqualTo(PENDING_UPLOAD);
        assertThat(images.countByComboId(comboId)).isEqualTo(1);
        assertThat(gallery.list(comboId)).isEmpty();
        assertThat(objects).containsOnlyKeys(abandoned.getThumbnailKey());
        makeDue(abandoned);
        var restartedCleanup = new ComboImageCleanupJob(operations, images, comboRepository, storage, properties, transactions);
        var beforeCleanup = LocalDateTime.now();
        restartedCleanup.run();

        assertThat(images.countByComboId(comboId)).isZero();
        assertThat(objects).isEmpty();
        var recheck = onlyOperation(comboId);
        assertThat(recheck.getStatus()).isEqualTo(RECHECK_UPLOAD);
        assertThat(recheck.getNextExecutionAt()).isBetween(beforeCleanup.plusDays(1), LocalDateTime.now().plusDays(1));
        objects.put(abandoned.getDetailKey(), new byte[]{1});
        restartedCleanup.run();
        assertThat(objects).containsKey(abandoned.getDetailKey());
        makeDue(recheck);
        restartedCleanup.run();

        assertThat(objects).isEmpty();
        assertThat(gallery.list(comboId)).isEmpty();
        var nextRecheck = onlyOperation(comboId);
        assertThat(nextRecheck.getStatus()).isEqualTo(RECHECK_UPLOAD);
        assertThat(nextRecheck.getNextExecutionAt()).isAfter(LocalDateTime.now().plusHours(23));
    }

    @Test
    void cleanupSurvivesRemovalOfTheComboAndCompletesAConfirmedUpload() {
        var photo = gallery.upload(comboId, png);
        gallery.delete(comboId, photo.id());
        var pending = onlyOperation(comboId);
        assertThat(pending.getStatus()).isEqualTo(CLEANUP_REQUIRED);
        assertThat(objects).containsOnlyKeys(key(photo.thumbnailUrl()), key(photo.detailUrl()));
        comboRepository.deleteById(comboId);

        cleanup.run();

        assertThat(objects).isEmpty();
        var complete = onlyOperation(comboId);
        assertThat(complete.getStatus()).isEqualTo(COMPLETE);
        assertThat(complete.getNextExecutionAt()).isNull();
        cleanup.run();
        verify(storage).delete(key(photo.thumbnailUrl()));
        verify(storage).delete(key(photo.detailUrl()));
    }

    @Test
    void successfulUploadWithSdkRetryIsReviewedAfterPhotoDeletion() {
        doAnswer(invocation -> {
            objects.put(invocation.getArgument(0), invocation.getArgument(1));
            return true;
        }).when(storage).putAndReportUncertainty(endsWith("/detail.webp"), any(byte[].class));
        var photo = gallery.upload(comboId, png);
        assertThat(onlyOperation(comboId).isUncertainWrite()).isTrue();
        gallery.delete(comboId, photo.id());

        cleanup.run();

        assertThat(objects).isEmpty();
        assertThat(onlyOperation(comboId).getStatus()).isEqualTo(RECHECK_UPLOAD);
    }

    private ComboImageResponse selectAfter(CountDownLatch start, Long imageId) throws InterruptedException {
        assertThat(start.await(20, TimeUnit.SECONDS)).isTrue();
        return gallery.setPrimary(comboId, imageId);
    }

    private Long createCombo() {
        return combos.create(new ComboWriteRequest("Combo de obra", "Pala y tubos", BigDecimal.TEN, List.of("OBRA"))).id();
    }

    private ComboImageStorageOperation onlyOperation(Long id) {
        return operations.findAll().stream().filter(operation -> operation.getComboId().equals(id))
                .findFirst().orElseThrow();
    }

    private void makeDue(ComboImageStorageOperation operation) {
        jdbc.update("UPDATE combo_image_storage_operations SET next_execution_at = ? WHERE id = ?",
                LocalDateTime.now().minus(Duration.ofMinutes(1)), operation.getId());
    }

    private static String key(String url) {
        return URI.create(url).getPath().substring(1);
    }
}
