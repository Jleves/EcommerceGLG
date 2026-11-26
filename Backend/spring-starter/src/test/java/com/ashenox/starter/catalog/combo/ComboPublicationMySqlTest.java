package com.ashenox.starter.catalog.combo;

import com.ashenox.starter.catalog.category.model.Category;
import com.ashenox.starter.catalog.category.repository.CategoryRepository;
import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageRepository;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.image.service.ComboImageConflictException;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import com.ashenox.starter.catalog.combo.image.storage.ComboImageCleanupJob;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.catalog.combo.service.ComboService;
import com.ashenox.starter.catalog.combo.service.PublicComboService;
import com.ashenox.starter.catalog.product.image.service.ProductImageService;
import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
import com.ashenox.starter.catalog.product.model.Product;
import com.ashenox.starter.catalog.product.repository.ProductRepository;
import com.ashenox.starter.catalog.product.variant.model.ProductVariant;
import com.ashenox.starter.catalog.product.variant.repository.ProductVariantRepository;
import com.ashenox.starter.shared.error.ResourceNotFoundException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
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
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.CLEANUP_REQUIRED;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.COMPLETE;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.PENDING_UPLOAD;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.PUBLISHED;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.RECHECK_UPLOAD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestPropertySource(properties = "app.images.cleanup-interval-ms=3600000")
class ComboPublicationMySqlTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class MySqlTestConfiguration {
        @Bean
        @ServiceConnection
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.4");
        }
    }

    @Autowired private ComboService combos;
    @Autowired private PublicComboService publicCombos;
    @Autowired private ComboRepository comboRepository;
    @Autowired private ComboImageService gallery;
    @Autowired private ComboImageRepository images;
    @Autowired private ComboImageStorageOperationRepository operations;
    @Autowired private ComboImageCleanupJob cleanup;
    @Autowired private CategoryRepository categories;
    @Autowired private ProductRepository products;
    @Autowired private ProductVariantRepository variants;
    @Autowired private ProductImageService productGallery;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @MockitoBean private S3ImageStorage storage;

    private final Set<String> objects = ConcurrentHashMap.newKeySet();
    private MockMultipartFile png;

    @BeforeEach
    void prepareStorage() throws Exception {
        operations.deleteAllInBatch();
        images.deleteAllInBatch();
        comboRepository.deleteAllInBatch();
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(40, 20, BufferedImage.TYPE_INT_RGB), "png", bytes);
        png = new MockMultipartFile("file", "combo.png", "image/png", bytes.toByteArray());
        when(storage.putAndReportUncertainty(anyString(), any(byte[].class))).thenAnswer(call -> {
            objects.add(call.getArgument(0));
            return false;
        });
        doAnswer(call -> {
            objects.add(call.getArgument(0));
            return null;
        }).when(storage).put(anyString(), any(byte[].class));
        doAnswer(call -> {
            objects.remove(call.getArgument(0));
            return null;
        }).when(storage).delete(anyString());
    }

    @Test
    void rollbackRestoresFichaSkusGalleryAndOperation() {
        long id = draft();
        var photo = gallery.upload(id, png);
        combos.setPublication(id, true);
        var operation = onlyOperation(id);

        transactions.executeWithoutResult(transaction -> {
            combos.delete(id);
            comboRepository.flush();
            assertThat(comboRepository.existsById(id)).isFalse();
            assertThat(skuCount(id)).isZero();
            assertThat(images.countByComboId(id)).isZero();
            assertThat(operationStatus(operation.getId())).isEqualTo(CLEANUP_REQUIRED);
            transaction.setRollbackOnly();
        });

        var detail = publicCombos.get(id);
        assertThat(combos.get(id).skus()).containsExactly("MATCH", "OTRO");
        assertThat(detail.images()).containsExactly(photo);
        assertThat(operationStatus(operation.getId())).isEqualTo(PUBLISHED);
        assertThat(objects).containsExactlyInAnyOrder(key(photo.thumbnailUrl()), key(photo.detailUrl()));
        verify(storage, never()).delete(anyString());
    }

    @Test
    void deletingAComboRecoversAnInterruptedUploadAndPreservesHistoricalOperations() {
        long id = draft();
        var previous = gallery.upload(id, png);
        gallery.delete(id, previous.id());
        var historical = onlyOperation(id);
        cleanup.run();
        assertThat(operationStatus(historical.getId())).isEqualTo(COMPLETE);

        when(storage.putAndReportUncertainty(endsWith("/thumb.webp"), any(byte[].class))).thenAnswer(call -> {
            objects.add(call.getArgument(0));
            throw new AssertionError("interrupción simulada durante la carga");
        });
        assertThatThrownBy(() -> gallery.upload(id, png)).isInstanceOf(AssertionError.class)
                .hasMessage("interrupción simulada durante la carga");
        var pending = operations.findAll().stream().filter(operation -> operation.getComboId().equals(id)
                && operation.getStatus() == PENDING_UPLOAD).findFirst().orElseThrow();

        combos.delete(id);
        assertThat(comboRepository.existsById(id)).isFalse();
        assertThat(skuCount(id)).isZero();
        assertThat(images.countByComboId(id)).isZero();
        assertThat(operationStatus(pending.getId())).isEqualTo(CLEANUP_REQUIRED);
        assertThat(operationStatus(historical.getId())).isEqualTo(COMPLETE);
        assertThat(objects).containsExactly(pending.getThumbnailKey());

        cleanup.run();
        assertThat(objects).isEmpty();
        assertThat(operationStatus(pending.getId())).isEqualTo(RECHECK_UPLOAD);
        objects.add(pending.getDetailKey());
        jdbc.update("UPDATE combo_image_storage_operations SET next_execution_at = ? WHERE id = ?",
                LocalDateTime.now().minusMinutes(1), pending.getId());
        cleanup.run();
        assertThat(objects).isEmpty();
        assertThat(operationStatus(pending.getId())).isEqualTo(RECHECK_UPLOAD);
    }

    @Test
    void deleteWaitsForAnActiveWriteAndPreventsTheUploadFromPublishing() throws Exception {
        long id = draft();
        var cover = gallery.upload(id, png);
        combos.setPublication(id, true);
        var writing = new CountDownLatch(1);
        var releaseWrite = new CountDownLatch(1);
        var comboLocked = new CountDownLatch(1);
        when(storage.putAndReportUncertainty(endsWith("/thumb.webp"), any(byte[].class))).thenAnswer(call -> {
            objects.add(call.getArgument(0));
            writing.countDown();
            assertThat(releaseWrite.await(20, TimeUnit.SECONDS)).isTrue();
            return false;
        });

        try (var pool = Executors.newFixedThreadPool(2)) {
            var upload = pool.submit(() -> gallery.upload(id, png));
            try {
                assertThat(writing.await(20, TimeUnit.SECONDS)).isTrue();
                var removal = pool.submit(() -> transactions.executeWithoutResult(transaction -> {
                    comboRepository.lockById(id).orElseThrow();
                    comboLocked.countDown();
                    combos.delete(id);
                }));
                assertThat(comboLocked.await(20, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> removal.get(400, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
                assertThat(publicCombos.get(id).images()).containsExactly(cover);
                releaseWrite.countDown();
                removal.get(20, TimeUnit.SECONDS);
                assertThatThrownBy(() -> upload.get(20, TimeUnit.SECONDS)).isInstanceOf(ExecutionException.class)
                        .hasCauseInstanceOf(ComboImageConflictException.class);
            } finally {
                releaseWrite.countDown();
            }
        }

        assertThatThrownBy(() -> publicCombos.get(id)).isInstanceOf(ResourceNotFoundException.class);
        assertThat(publicCombos.list(0, 20).content()).isEmpty();
        assertThat(images.countByComboId(id)).isZero();
        var remaining = operations.findAll();
        assertThat(remaining).hasSize(2).allSatisfy(operation -> {
            assertThat(operation.getStatus()).isEqualTo(CLEANUP_REQUIRED);
            assertThat(objects).contains(operation.getThumbnailKey(), operation.getDetailKey());
        });
        cleanup.run();
        assertThat(objects).isEmpty();
        assertThat(operations.findAll()).allSatisfy(operation -> assertThat(operation.getStatus()).isEqualTo(COMPLETE));
    }

    @Test
    void cleanupLeavesTheMatchingProductPriceSkuAndGalleryIntact() {
        Category category = categories.saveAndFlush(Category.builder().nombre("Materiales eliminacion combo")
                .nombreNormalizado("materiales eliminacion combo").icono("brick").build());
        Product product = products.saveAndFlush(Product.builder().category(category).nombre("Pala").build());
        long id = product.getId();
        BigDecimal price = new BigDecimal("75.50");
        var variant = variants.saveAndFlush(ProductVariant.builder().product(product).sku("MATCH").skuNormalizado("match")
                .precioReferencia(price).activo(true).disponible(true).build());
        var productPhoto = productGallery.upload(id, png);
        jdbc.update("""
                INSERT INTO combos (id, nombre, descripcion, precio_referencia, created_at, updated_at)
                VALUES (?, 'Combo', 'Pala y tubos', 10.00, CURRENT_TIMESTAMP(6), CURRENT_TIMESTAMP(6))
                """, id);
        combos.update(id, request());
        var comboPhoto = gallery.upload(id, png);
        combos.setPublication(id, true);
        assertThat(combos.get(id).skus()).contains("MATCH");
        assertThat(publicCombos.get(id).images()).containsExactly(comboPhoto);

        combos.delete(id);
        assertThat(objects).contains(key(comboPhoto.thumbnailUrl()), key(comboPhoto.detailUrl()));
        assertThat(skuCount(id)).isZero();
        cleanup.run();

        assertThat(products.existsById(id)).isTrue();
        var storedVariant = variants.findById(variant.getId()).orElseThrow();
        assertThat(storedVariant.getSku()).isEqualTo("MATCH");
        assertThat(storedVariant.getPrecioReferencia()).isEqualByComparingTo(price);
        assertThat(productGallery.list(id)).containsExactly(productPhoto);
        assertThat(objects).containsExactlyInAnyOrder(key(productPhoto.thumbnailUrl()), key(productPhoto.detailUrl()));
        verify(storage, never()).delete(key(productPhoto.thumbnailUrl()));
        verify(storage, never()).delete(key(productPhoto.detailUrl()));
        assertThat(operationStatus(onlyOperation(id).getId())).isEqualTo(COMPLETE);
    }

    private long draft() {
        return combos.create(request()).id();
    }

    private static ComboWriteRequest request() {
        return new ComboWriteRequest("Combo", "Pala y tubos", BigDecimal.TEN, List.of("MATCH", "OTRO"));
    }

    private int skuCount(long id) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM combo_skus WHERE combo_id = ?", Integer.class, id);
    }

    private ComboImageStorageOperation onlyOperation(long id) {
        var matching = operations.findAll().stream().filter(operation -> operation.getComboId().equals(id)).toList();
        assertThat(matching).hasSize(1);
        return matching.getFirst();
    }

    private ComboImageStorageOperation.Status operationStatus(long id) {
        return operations.findById(id).orElseThrow().getStatus();
    }

    private static String key(String url) {
        return URI.create(url).getPath().substring(1);
    }
}
