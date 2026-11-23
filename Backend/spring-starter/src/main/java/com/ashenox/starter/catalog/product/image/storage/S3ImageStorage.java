package com.ashenox.starter.catalog.product.image.storage;

import com.ashenox.starter.shared.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import software.amazon.awssdk.core.metrics.CoreMetric;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.metrics.MetricCollection;
import software.amazon.awssdk.metrics.MetricPublisher;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.concurrent.atomic.AtomicBoolean;

@Component
@RequiredArgsConstructor
public class S3ImageStorage {
    private final S3Client s3;
    private final AppProperties properties;

    public void put(String key, byte[] webp) {
        s3.putObject(putRequest(key).build(), RequestBody.fromBytes(webp));
    }

    public boolean putAndReportUncertainty(String key, byte[] webp) {
        AtomicBoolean uncertain = new AtomicBoolean(true);
        MetricPublisher publisher = new MetricPublisher() {
            @Override
            public void publish(MetricCollection metrics) {
                // A previous attempt may still reach S3 even if the final attempt succeeded.
                var retries = metrics.metricValues(CoreMetric.RETRY_COUNT);
                uncertain.set(retries.isEmpty() || retries.stream().anyMatch(count -> count != 0));
            }

            @Override
            public void close() {}
        };
        s3.putObject(putRequest(key).overrideConfiguration(config -> config.addMetricPublisher(publisher)).build(),
                RequestBody.fromBytes(webp));
        return uncertain.get();
    }

    private PutObjectRequest.Builder putRequest(String key) {
        return PutObjectRequest.builder()
                .bucket(properties.getImages().getBucket())
                .key(key)
                .contentType("image/webp")
                .cacheControl("public, max-age=" + properties.getImages().getCacheTtl().toSeconds());
    }

    public void delete(String key) {
        s3.deleteObject(DeleteObjectRequest.builder()
                .bucket(properties.getImages().getBucket()).key(key).build());
    }
}
