package com.ashenox.starter.catalog.product.image;

import com.ashenox.starter.catalog.product.image.storage.S3ImageStorage;
import com.ashenox.starter.shared.config.AppProperties;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import software.amazon.awssdk.core.metrics.CoreMetric;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.metrics.MetricCollector;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class S3ImageStorageTest {
    @Test
    void sendsWebpContentTypeAndOneDayCacheHeaderToConfiguredBucket() {
        AppProperties properties = new AppProperties();
        properties.getImages().setBucket("staging-bucket");
        S3Client client = mock(S3Client.class);
        new S3ImageStorage(client, properties).put("products/1/images/2/rev/thumb.webp", new byte[]{1, 2, 3});
        ArgumentCaptor<PutObjectRequest> request = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(client).putObject(request.capture(), any(RequestBody.class));
        assertThat(request.getValue().bucket()).isEqualTo("staging-bucket");
        assertThat(request.getValue().contentType()).isEqualTo("image/webp");
        assertThat(request.getValue().cacheControl()).isEqualTo("public, max-age=86400");
        assertThat(request.getValue().overrideConfiguration()).isEmpty();
    }

    @Test
    void tracksSuccessfulWritesWithRetriesOrMissingMetricsAsUncertain() {
        var client = mock(S3Client.class);
        var storage = new S3ImageStorage(client, new AppProperties());
        doAnswer(invocation -> {
            PutObjectRequest request = invocation.getArgument(0);
            MetricCollector metrics = MetricCollector.create("ApiCall");
            if (request.key().endsWith("thumb.webp")) {
                metrics.reportMetric(CoreMetric.RETRY_COUNT, 0);
            } else if (request.key().endsWith("detail.webp")) {
                metrics.reportMetric(CoreMetric.RETRY_COUNT, 1);
            }
            request.overrideConfiguration().orElseThrow().metricPublishers().getFirst().publish(metrics.collect());
            return PutObjectResponse.builder().build();
        }).when(client).putObject(any(PutObjectRequest.class), any(RequestBody.class));

        String prefix = "combos/1/images/2/rev/";
        assertThat(storage.putAndReportUncertainty(prefix + "thumb.webp", new byte[]{1})).isFalse();
        assertThat(storage.putAndReportUncertainty(prefix + "detail.webp", new byte[]{1})).isTrue();
        assertThat(storage.putAndReportUncertainty(prefix + "missing-metrics.webp", new byte[]{1})).isTrue();
    }
}
