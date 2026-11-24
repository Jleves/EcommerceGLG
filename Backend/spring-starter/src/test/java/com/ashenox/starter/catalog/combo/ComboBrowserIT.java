package com.ashenox.starter.catalog.combo;

import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.image.storage.ComboImageCleanupJob;
import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
import com.ashenox.starter.user.model.Role;
import com.ashenox.starter.user.model.User;
import com.ashenox.starter.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.COMPLETE;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.RECHECK_UPLOAD;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** Explicit browser run with Spring HTTP, Flyway, MySQL and a local object store. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "metrics.enabled=false",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "app.images.cleanup-interval-ms=3600000"
})
@ActiveProfiles("test")
@Testcontainers
class ComboBrowserIT {
    private static final String STAFF = "combos-browser@example.com";
    private static final String PASSWORD = "combos-browser-test-password";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @DynamicPropertySource
    static void mysql(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate sql;
    @Autowired UserRepository users;
    @Autowired PasswordEncoder passwords;
    @Autowired ComboImageCleanupJob cleanup;
    @Autowired ComboImageStorageOperationRepository operations;
    @MockitoBean S3ImageStorage storage;

    @Test
    void validatesCampaignFromDraftToCleanup(@TempDir Path temp) throws Exception {
        seed();
        Path objects = Files.createDirectory(temp.resolve("objects"));
        Path first = photo(temp.resolve("verano.png"), Color.ORANGE);
        Path second = photo(temp.resolve("portada.png"), Color.BLUE);
        var failedDetail = new AtomicReference<String>();
        configureStorage(objects, failedDetail);

        runBrowser(temp, objects, first, second);

        assertThat(failedDetail.get()).as("induced detail write failure").isNotNull();
        String orphan = failedDetail.get().replace("detail.webp", "thumb.webp");
        assertThat(objects.resolve(orphan)).isRegularFile();
        assertThat(objects.resolve(failedDetail.get())).doesNotExist();
        assertThat(count("SELECT COUNT(*) FROM combos")).isZero();
        assertThat(count("SELECT COUNT(*) FROM combo_skus")).isZero();
        assertThat(count("SELECT COUNT(*) FROM combo_images")).isZero();
        assertThat(count("SELECT COUNT(*) FROM product_images WHERE product_id=1")).isOne();
        assertThat(sql.queryForObject("SELECT precio_referencia FROM product_variants WHERE id=1",
                java.math.BigDecimal.class)).isEqualByComparingTo("500.00");

        cleanup.run();

        assertThat(objects.resolve(orphan)).doesNotExist();
        try (var remaining = Files.walk(objects)) {
            assertThat(remaining.filter(Files::isRegularFile)
                    .map(objects::relativize).map(Path::toString).map(path -> path.replace('\\', '/')).toList())
                    .hasSize(2).allMatch(key -> key.startsWith("products/1/images/"));
        }
        var result = operations.findAll();
        assertThat(result).extracting(ComboImageStorageOperation::getStatus)
                .containsExactlyInAnyOrder(RECHECK_UPLOAD, COMPLETE, COMPLETE, COMPLETE);
        assertThat(result).filteredOn(operation -> operation.getDetailKey().equals(failedDetail.get()))
                .singleElement().satisfies(operation -> {
                    assertThat(operation.getStatus()).isEqualTo(RECHECK_UPLOAD);
                    assertThat(operation.getNextExecutionAt()).isNotNull();
                });
        System.out.println("Combos local: MySQL reconciled; four image operations cleaned; product WebPs preserved.");
    }

    private void configureStorage(Path objects, AtomicReference<String> failedDetail) {
        doAnswer(call -> {
            writeObject(objects, call.getArgument(0), call.getArgument(1));
            return null;
        }).when(storage).put(anyString(), any(byte[].class));
        when(storage.putAndReportUncertainty(anyString(), any(byte[].class))).thenAnswer(call -> {
            String key = call.getArgument(0);
            if (key.startsWith("combos/") && key.endsWith("/detail.webp")
                    && failedDetail.compareAndSet(null, key)) {
                throw new IllegalStateException("Induced failure after writing the thumbnail");
            }
            writeObject(objects, key, call.getArgument(1));
            return false;
        });
        doAnswer(call -> {
            Files.deleteIfExists(objects.resolve(call.getArgument(0, String.class)));
            return null;
        }).when(storage).delete(anyString());
    }

    private static void writeObject(Path objects, String key, byte[] bytes) throws Exception {
        Path target = objects.resolve(key);
        Files.createDirectories(target.getParent());
        Files.write(target, bytes);
    }

    private static Path photo(Path target, Color color) throws Exception {
        var image = new BufferedImage(320, 160, BufferedImage.TYPE_INT_RGB);
        var graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
        } finally {
            graphics.dispose();
        }
        assertThat(ImageIO.write(image, "png", target.toFile())).isTrue();
        return target;
    }

    private void seed() {
        users.saveAndFlush(User.builder().email(STAFF).passwordHash(passwords.encode(PASSWORD))
                .role(Role.USER).enabled(true).build());
        sql.update("""
                INSERT INTO categories(id,nombre,nombre_normalizado,icono,activo,created_at,updated_at)
                VALUES(1,'Materiales para la prueba','materiales para la prueba','brick',TRUE,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO products(id,category_id,nombre,activo,destacado,created_at,updated_at)
                VALUES(1,1,'Cemento original',TRUE,FALSE,NOW(),NOW())
                """);
        sql.update("""
                INSERT INTO product_variants(id,product_id,sku,precio_referencia,disponible,activo,created_at,updated_at)
                VALUES(1,1,'CEM-50',500,TRUE,TRUE,NOW(),NOW())
                """);
    }

    private long count(String query) {
        return sql.queryForObject(query, Long.class);
    }

    private void runBrowser(Path temp, Path objects, Path first, Path second) throws Exception {
        var frontend = Path.of("../../Frontend/react-starter").toAbsolutePath().normalize();
        var log = temp.resolve("browser.log");
        var command = new ProcessBuilder("node", "e2e/combos-lifecycle.mjs")
                .directory(frontend.toFile()).redirectErrorStream(true).redirectOutput(log.toFile());
        var environment = command.environment();
        environment.put("COMBOS_TEST_API", "http://127.0.0.1:" + port);
        environment.put("COMBOS_TEST_EMAIL", STAFF);
        environment.put("COMBOS_TEST_PASSWORD", PASSWORD);
        environment.put("COMBOS_TEST_OBJECTS", objects.toString());
        environment.put("COMBOS_TEST_FIRST_PHOTO", first.toString());
        environment.put("COMBOS_TEST_SECOND_PHOTO", second.toString());
        Process browser = command.start();
        boolean completed;
        try {
            completed = browser.waitFor(180, TimeUnit.SECONDS);
        } finally {
            if (browser.isAlive()) {
                browser.descendants().forEach(ProcessHandle::destroyForcibly);
                browser.destroyForcibly().waitFor(10, TimeUnit.SECONDS);
            }
        }
        String output = Files.readString(log);
        assertThat(completed).as("browser completed%n%s", output).isTrue();
        assertThat(browser.exitValue()).as("browser assertions passed%n%s", output).isZero();
        System.out.println(output);
    }
}
