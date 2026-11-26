package com.ashenox.starter.catalog.combo;

import com.ashenox.starter.catalog.category.model.Category;
import com.ashenox.starter.catalog.category.repository.CategoryRepository;
import com.ashenox.starter.catalog.combo.dto.ComboResponse;
import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.model.ComboStatus;
import com.ashenox.starter.catalog.combo.service.ComboService;
import com.ashenox.starter.catalog.product.model.Product;
import com.ashenox.starter.catalog.product.repository.ProductRepository;
import com.ashenox.starter.catalog.product.variant.model.ProductVariant;
import com.ashenox.starter.catalog.product.variant.repository.ProductVariantRepository;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ComboPersistenceMySqlTest {
    @TestConfiguration(proxyBeanMethods = false)
    static class MySqlTestConfiguration {
        @Bean
        @ServiceConnection
        MySQLContainer mysqlContainer() {
            return new MySQLContainer("mysql:8.4");
        }
    }

    @Autowired private ComboService service;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate transactions;
    @Autowired private CategoryRepository categories;
    @Autowired private ProductRepository products;
    @Autowired private ProductVariantRepository variants;

    @Test
    void flywayEnforcesPriceStateSkuPositionAndOwnershipAndAddsPublicationIndex() {
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM flyway_schema_history WHERE version = '17' AND success = TRUE
                """, Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForList("""
                SELECT COLUMN_NAME FROM information_schema.STATISTICS
                WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'combos'
                    AND INDEX_NAME = 'idx_combos_publication'
                ORDER BY SEQ_IN_INDEX
                """, String.class)).containsExactly("estado", "last_published_at", "id");

        Long id = service.create(request("Restricciones", "1.00", "C-1")).id();
        assertThat(jdbc.queryForObject("SELECT estado FROM combos WHERE id = ?", String.class, id))
                .isEqualTo("DRAFT");
        assertThat(jdbc.queryForObject("SELECT last_published_at FROM combos WHERE id = ?", Object.class, id))
                .isNull();
        assertSqlError(3819, () -> jdbc.update("UPDATE combos SET precio_referencia = 0 WHERE id = ?", id));
        assertSqlError(3819, () -> jdbc.update("UPDATE combos SET estado = 'UNKNOWN' WHERE id = ?", id));
        assertSqlError(1062, () -> insertSku(id, 0, "C-2", "c-2"));
        assertSqlError(1062, () -> insertSku(id, 1, "c-1", "c-1"));
        assertSqlError(3819, () -> insertSku(id, 5, "C-2", "c-2"));
        assertSqlError(1452, () -> insertSku(Long.MAX_VALUE, 0, "C-2", "c-2"));
    }

    @Test
    void persistsReorderingAndAllowsSkuReuseBetweenCombosAndWithAVariant() {
        Category category = categories.saveAndFlush(Category.builder().nombre("Materiales de combos")
                .nombreNormalizado("materiales de combos").icono("brick").build());
        Product product = products.saveAndFlush(Product.builder().category(category).nombre("Tubo").build());
        ProductVariant variant = variants.saveAndFlush(ProductVariant.builder().product(product)
                .sku("TUBO-A").skuNormalizado("tubo-a").precioReferencia(new BigDecimal("75.00"))
                .activo(true).disponible(true).build());
        String expandedSku = "İ".repeat(160);
        Long first = service.create(request("Primer combo", "1234567890123.45", "TUBO-A", "TUBO-Á")).id();
        Long second = service.create(request("Segundo combo", "1.00", "tubo-a", expandedSku)).id();

        ComboResponse edited = service.update(first, request("Combo reordenado", "1234567890123.45",
                "TUBO-Á", " TUBO-A "));
        assertThat(edited).isEqualTo(service.get(first));
        assertThat(edited.estado()).isEqualTo(ComboStatus.DRAFT);
        assertThat(edited.precioReferencia()).isEqualByComparingTo("1234567890123.45");
        assertThat(storedSkus(first)).containsExactly("TUBO-Á", "TUBO-A");
        assertThat(storedSkus(second)).containsExactly("tubo-a", expandedSku);
        assertThat(variants.findById(variant.getId()).orElseThrow().getSku()).isEqualTo("TUBO-A");
        assertThat(variants.findById(variant.getId()).orElseThrow().getPrecioReferencia())
                .isEqualByComparingTo("75.00");
    }

    @Test
    void rollbackAfterFlushingAnEditPreservesTheEntireOriginalDraft() {
        ComboResponse initial = service.create(request("Antes", "123.45", "B-2", "A-1"));

        assertThatThrownBy(() -> transactions.executeWithoutResult(status -> {
            service.update(initial.id(), request("Después", "321.00", "A-1", "C-3"));
            assertThat(storedSkus(initial.id())).containsExactly("A-1", "C-3");
            throw new IllegalStateException("Fallo después del flush");
        })).isInstanceOf(IllegalStateException.class).hasMessage("Fallo después del flush");

        assertThat(service.get(initial.id())).isEqualTo(initial);
        assertThat(storedSkus(initial.id())).containsExactly("B-2", "A-1");
    }

    @Test
    void concurrentEditsStoreOneWholeDraftAtATime() throws Exception {
        Long id = service.create(request("Original", "1.00", "A", "B")).id();
        CountDownLatch firstFlushed = new CountDownLatch(1);
        CountDownLatch secondStarted = new CountDownLatch(1);
        CountDownLatch releaseFirst = new CountDownLatch(1);

        try (var workers = Executors.newFixedThreadPool(2)) {
            var first = workers.submit(() -> transactions.execute(status -> {
                ComboResponse edited = service.update(id, request("Primera edición", "2.00", "B", "A"));
                firstFlushed.countDown();
                await(releaseFirst);
                return edited;
            }));
            var second = workers.submit(() -> {
                await(firstFlushed);
                secondStarted.countDown();
                return service.update(id, request("Segunda edición", "3.00", "A", "C", "B"));
            });

            try {
                await(secondStarted);
                assertThatThrownBy(() -> second.get(250, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
            } finally {
                releaseFirst.countDown();
            }

            ComboResponse earlier = first.get(15, TimeUnit.SECONDS);
            ComboResponse later = second.get(15, TimeUnit.SECONDS);
            assertThat(earlier.skus()).containsExactly("B", "A");
            assertThat(later.skus()).containsExactly("A", "C", "B");
            assertThat(service.get(id)).isEqualTo(later);
        }
    }

    private List<String> storedSkus(Long comboId) {
        return jdbc.queryForList("SELECT sku FROM combo_skus WHERE combo_id = ? ORDER BY position",
                String.class, comboId);
    }

    private void insertSku(Long comboId, int position, String sku, String normalized) {
        jdbc.update("INSERT INTO combo_skus (combo_id, position, sku, sku_normalizado) VALUES (?, ?, ?, ?)",
                comboId, position, sku, normalized);
    }

    private static void assertSqlError(int code, ThrowingCallable operation) {
        assertThatThrownBy(operation).hasCauseInstanceOf(SQLException.class)
                .satisfies(error -> assertThat(((SQLException) error.getCause()).getErrorCode()).isEqualTo(code));
    }

    private static ComboWriteRequest request(String name, String price, String... skus) {
        return new ComboWriteRequest(name, "Dos tubos", new BigDecimal(price), List.of(skus));
    }

    private static void await(CountDownLatch latch) {
        try {
            assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new AssertionError("La edición concurrente fue interrumpida", exception);
        }
    }
}
