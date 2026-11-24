package com.ashenox.starter.catalog.combo.image;

import com.ashenox.starter.catalog.combo.dto.ComboWriteRequest;
import com.ashenox.starter.catalog.combo.image.dto.ComboImageResponse;
import com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation;
import com.ashenox.starter.catalog.combo.image.repository.ComboImageStorageOperationRepository;
import com.ashenox.starter.catalog.combo.image.service.ComboImageService;
import com.ashenox.starter.catalog.combo.image.storage.ComboImageCleanupJob;
import com.ashenox.starter.catalog.combo.repository.ComboRepository;
import com.ashenox.starter.catalog.combo.service.ComboService;
import com.sksamuel.scrimage.ImmutableImage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.S3Exception;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.COMPLETE;
import static com.ashenox.starter.catalog.combo.image.model.ComboImageStorageOperation.Status.RECHECK_UPLOAD;
import static org.assertj.core.api.Assertions.assertThat;

/** Opt-in check of the Sprint 3 staging bucket with a disposable MySQL database. */
@SpringBootTest(properties = {
        "metrics.enabled=false",
        "spring.datasource.driver-class-name=com.mysql.cj.jdbc.Driver",
        "app.images.cleanup-interval-ms=3600000"
})
@ActiveProfiles("test")
@Testcontainers
class ComboImageStagingIT {
    private static final String BUCKET = "glgcorralon-product-images-staging-121026";
    private static final String CDN = "https://d296ipo7jtz4ug.cloudfront.net";
    private static final String REGION = "us-east-1";

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @DynamicPropertySource
    static void staging(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", MYSQL::getJdbcUrl);
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
        properties.add("app.images.bucket", () -> BUCKET);
        properties.add("app.images.cloud-front-base-url", () -> CDN);
        properties.add("app.images.region", () -> REGION);
    }

    @Autowired ComboService combos;
    @Autowired ComboImageService gallery;
    @Autowired ComboRepository comboRepository;
    @Autowired ComboImageStorageOperationRepository operations;
    @Autowired ComboImageCleanupJob cleanup;
    @Autowired S3Client s3;

    @Test
    void writesServesAndCleansOnlyThisRunsImages() throws Exception {
        assertThat(Boolean.getBoolean("combosStaging"))
                .as("explicit opt-in for writes to Sprint 3 staging: -DcombosStaging=true").isTrue();
        try (var credentials = DefaultCredentialsProvider.builder().build()) {
            credentials.resolveCredentials();
        }
        System.out.println("Combos staging: AWS credentials resolved; starting isolated image checks.");

        List<Long> fixtureIds = new ArrayList<>();
        Throwable primaryFailure = null;
        try (var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build()) {
            long comboId = create("Combo de prueba Sprint 9", fixtureIds);
            long controlId = create("Combo de control Sprint 9", fixtureIds);
            ComboImageResponse photo = gallery.upload(comboId, photo());
            ComboImageResponse control = gallery.upload(controlId, photo());
            var mainOperation = operation(comboId, photo.id());
            var controlOperation = operation(controlId, control.id());

            verifyDelivery(http, mainOperation.getThumbnailKey(), photo.thumbnailUrl(), 400);
            verifyDelivery(http, mainOperation.getDetailKey(), photo.detailUrl(), 1200);
            verifyS3Webp(controlOperation.getThumbnailKey(), 400);
            verifyS3Webp(controlOperation.getDetailKey(), 1200);

            deleteAndVerify(comboId, photo.id());
            verifyS3Webp(controlOperation.getThumbnailKey(), 400);
            verifyS3Webp(controlOperation.getDetailKey(), 1200);
            reportCachedResponse(http, photo.thumbnailUrl(), "thumbnail");
            reportCachedResponse(http, photo.detailUrl(), "detail");

            deleteAndVerify(controlId, control.id());
            System.out.println("Combos staging: both fixtures cleaned and control survived the first deletion.");
        } catch (Exception | AssertionError failure) {
            primaryFailure = failure;
            throw failure;
        } finally {
            if (primaryFailure != null) {
                try {
                    recoverFixtures(fixtureIds);
                } catch (RuntimeException | AssertionError recoveryFailure) {
                    primaryFailure.addSuppressed(recoveryFailure);
                }
            }
        }
    }

    private long create(String name, List<Long> fixtureIds) {
        long id = combos.create(new ComboWriteRequest(name, "Imagen sintética descartable",
                BigDecimal.ONE, List.of("E2E-SPRINT9"))).id();
        fixtureIds.add(id);
        return id;
    }

    private ComboImageStorageOperation operation(long comboId, long imageId) {
        var result = operations.findAll().stream()
                .filter(row -> row.getComboId() == comboId && row.getImageId() == imageId)
                .findFirst().orElseThrow();
        assertThat(result.hasExpectedKeys()).isTrue();
        return result;
    }

    private void verifyDelivery(HttpClient http, String key, String url, int width) throws Exception {
        URI expected = URI.create(CDN + "/" + key);
        assertThat(url).isEqualTo(expected.toString());
        verifyS3Webp(key, width);
        var response = http.send(imageRequest(url), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).as("CloudFront GET for %s", key).isEqualTo(200);
        assertThat(response.headers().firstValue("content-type").orElse("")).startsWith("image/webp");
        assertThat(ImmutableImage.loader().fromBytes(response.body()).width).isEqualTo(width);
        System.out.printf("Combos staging: signed S3 and CloudFront WebP %d px verified.%n", width);
    }

    private void verifyS3Webp(String key, int width) throws Exception {
        var object = s3.getObjectAsBytes(request -> request.bucket(BUCKET).key(key));
        assertThat(object.response().contentType()).isEqualTo("image/webp");
        assertThat(ImmutableImage.loader().fromBytes(object.asByteArray()).width).isEqualTo(width);
    }

    private void deleteAndVerify(long comboId, long imageId) {
        combos.delete(comboId);
        cleanup.run();

        var result = operation(comboId, imageId);
        assertThat(result.getStatus()).isIn(COMPLETE, RECHECK_UPLOAD);
        assertThat(result.getAttempts()).isZero();
        assertThat(comboRepository.existsById(comboId)).isFalse();
        assertThat(originStatus(result.getThumbnailKey())).isIn(403, 404);
        assertThat(originStatus(result.getDetailKey())).isIn(403, 404);
    }

    private int originStatus(String key) {
        try {
            return s3.headObject(request -> request.bucket(BUCKET).key(key)).sdkHttpResponse().statusCode();
        } catch (S3Exception failure) {
            return failure.statusCode();
        }
    }

    private static void reportCachedResponse(HttpClient http, String url, String variant) throws Exception {
        var response = http.send(imageRequest(url), HttpResponse.BodyHandlers.discarding());
        System.out.printf("Combos staging: CloudFront %s after S3 cleanup, HTTP %d, x-cache=%s, age=%s.%n",
                variant, response.statusCode(), response.headers().firstValue("x-cache").orElse("-"),
                response.headers().firstValue("age").orElse("-"));
    }

    private static HttpRequest imageRequest(String url) {
        return HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(20)).GET().build();
    }

    private void recoverFixtures(List<Long> ids) {
        for (Long id : ids) {
            if (comboRepository.existsById(id)) {
                combos.delete(id);
            }
        }
        cleanup.run();
        for (var entry : operations.findAll()) {
            if (ids.contains(entry.getComboId()) && entry.hasExpectedKeys()
                    && entry.getStatus() != COMPLETE && entry.getStatus() != RECHECK_UPLOAD) {
                System.out.printf("Combos staging: fallback deletes only fixture keys %s and %s.%n",
                        entry.getThumbnailKey(), entry.getDetailKey());
                s3.deleteObject(request -> request.bucket(BUCKET).key(entry.getThumbnailKey()));
                s3.deleteObject(request -> request.bucket(BUCKET).key(entry.getDetailKey()));
            }
        }
    }

    private static MockMultipartFile photo() throws Exception {
        var image = new BufferedImage(1600, 800, BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        assertThat(ImageIO.write(image, "png", bytes)).isTrue();
        return new MockMultipartFile("file", "combo-sprint9.png", "image/png", bytes.toByteArray());
    }
}
